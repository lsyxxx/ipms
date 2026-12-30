package com.abt.sys.service.impl;

import com.abt.common.util.TokenUtil;
import com.abt.sys.config.WeChatNotificationProperties;
import com.abt.sys.exception.BusinessException;
import com.abt.sys.model.dto.WeChatNotificationEvent;
import com.abt.sys.model.dto.WeChatNotificationEvent.Kind;
import com.abt.sys.model.dto.WeChatNotificationStatus;
import com.abt.sys.model.entity.SystemMessage;
import com.abt.sys.model.entity.WeChatNotification;
import com.abt.sys.model.entity.WeChatNotificationReceipt;
import com.abt.sys.repository.*;
import com.abt.sys.service.WeChatNotificationService;
import com.abt.sys.service.WeChatOfficialAccountMessageService.SendResult;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static com.abt.sys.config.SystemConstants.*;
import static com.abt.sys.model.dto.WeChatNotificationStatus.State.*;

/** 持久化业务通知，按微信受理和回执推进投递状态。 */
@Service
@Slf4j
public class WeChatNotificationServiceImpl implements WeChatNotificationService {
    private static final int MAX_ATTEMPTS = 3;
    private static final int SEND_BATCH_SIZE = 20;
    private static final List<Integer> COPY_VISIBLE = List.of(STATUS_UNREAD, STATUS_READ);
    private static final List<WeChatNotificationStatus.State> READY = List.of(PENDING, RETRY);

    private final WeChatNotificationProperties properties;
    private final WeChatNotificationRepository notifications;
    private final WeChatNotificationReceiptRepository receipts;
    private final WeChatOfficialAccountBindingRepository bindings;
    private final EmployeeRepository employees;
    private final SystemMessageRepository messages;
    private final String appId;

    public WeChatNotificationServiceImpl(WeChatNotificationProperties properties, WeChatNotificationRepository notifications,
            WeChatNotificationReceiptRepository receipts, WeChatOfficialAccountBindingRepository bindings,
            EmployeeRepository employees, SystemMessageRepository messages,
            @Value("${wechat.official-account.app-id:}") String appId) {
        this.properties = properties;
        this.notifications = notifications;
        this.receipts = receipts;
        this.bindings = bindings;
        this.employees = employees;
        this.messages = messages;
        this.appId = appId;
    }

    @Override
    @Transactional
    public void enqueue(WeChatNotificationEvent event) {
        if (!properties.isEnabled() || StringUtils.isBlank(appId) || StringUtils.isBlank(event.userId())) {
            return;
        }
        saveEvent(event);
    }

    @Override
    @Transactional
    public WeChatNotificationStatus sendTest(String messageId) {
        String userId = TokenUtil.getUseridFromAuthToken();
        if (!properties.isTestEnabled() || StringUtils.isBlank(appId)) {
            throw new BusinessException("公众号测试发送未启用");
        }
        if (employees.findActiveWorkflowCopyRecipients(List.of(userId)).isEmpty()
                || bindings.findByAppIdAndUserIdAndFollowedTrue(appId, userId).isEmpty()) {
            throw new BusinessException("仅已绑定且关注服务号的在职员工可测试发送");
        }
        SystemMessage message = messages.findByIdAndToIdAndTypeIdAndToStatusIn(messageId, userId,
                SYSMSG_TYPE_ID_COPY, COPY_VISIBLE).orElseThrow(() -> new BusinessException("本人抄送消息不存在"));
        var event = new WeChatNotificationEvent(Kind.TEST_COPY, messageId, "TEST_COPY:" + messageId,
                userId, message.getService(), null, null, message.getEntityId());
        return status(saveEvent(event));
    }

    @Override
    @Transactional(readOnly = true)
    public WeChatNotificationStatus findStatus(Long id) {
        return notifications.findByIdAndAppIdAndUserId(id, appId, TokenUtil.getUseridFromAuthToken())
                .map(this::status).orElseThrow(() -> new BusinessException("本人微信通知记录不存在"));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> findDue() {
        List<Kind> kinds = Arrays.stream(Kind.values()).filter(this::enabled).toList();
        if (kinds.isEmpty() || StringUtils.isBlank(appId)) {
            return List.of();
        }
        return notifications.findDue(appId, READY, kinds, LocalDateTime.now(), PageRequest.of(0, SEND_BATCH_SIZE));
    }

    @Override
    @Transactional
    public Optional<Delivery> claim(Long id) {
        var row = notifications.findForUpdate(id).orElse(null);
        LocalDateTime now = LocalDateTime.now();
        if (row == null || !appId.equals(row.getAppId()) || !READY.contains(row.getState()) || !enabled(row.getKind())
                || row.getNextAttemptTime().isAfter(now)) {
            return Optional.empty();
        }
        if (row.getKind().isTodo()
                && notifications.existsByAppIdAndKindAndSourceIdAndIdGreaterThan(appId, Kind.TODO, row.getSourceId(), id)) {
            row.setState(SKIPPED);
            row.setResultMessage("待办已有更晚的分配记录");
            row.setUpdateTime(now);
            return Optional.empty();
        }
        var binding = bindings.findByAppIdAndUserIdAndFollowedTrue(appId, row.getUserId());
        if (binding.isEmpty() || employees.findActiveWorkflowCopyRecipients(List.of(row.getUserId())).isEmpty()) {
            row.setState(SKIPPED);
            row.setResultMessage("员工未绑定、未关注或账号已停用");
            row.setUpdateTime(now);
            return Optional.empty();
        }
        if (row.getKind() == Kind.TODO && hasEarlierTodoSend(row, now)) return Optional.empty();
        String workflowSummary = null;
        if (!row.getKind().isTodo()) {
            var message = messages.findByIdAndToIdAndTypeIdAndToStatusIn(row.getSourceId(),
                    row.getUserId(), SYSMSG_TYPE_ID_COPY, COPY_VISIBLE);
            if (message.isEmpty()) {
                row.setState(SKIPPED);
                row.setResultMessage("站内抄送已移除");
                row.setUpdateTime(now);
                return Optional.empty();
            }
            workflowSummary = message.get().getWorkflowSummary();
        }
        row.setState(SENDING);
        row.setUpdateTime(now);
        row.setAttemptCount(row.getAttemptCount() + 1);
        return Optional.of(new Delivery(row.getId(), binding.get().getOpenId(), new WeChatNotificationEvent(
                row.getKind(), row.getSourceId(), row.getEventKey(), row.getUserId(), row.getProcessKey(),
                row.getProcessName(), row.getTaskName(), row.getBusinessId()), row.getCreateTime(), workflowSummary));
    }

    @Override
    @Transactional
    public void finish(Long id, SendResult result) {
        var row = notifications.findForUpdate(id).orElseThrow();
        if (row.getState() != SENDING) {
            return;
        }
        row.setUpdateTime(LocalDateTime.now());
        row.setWeChatErrorCode(result.weChatErrorCode());
        row.setResultMessage(result.message());
        switch (result.status()) {
            case ACCEPTED -> {
                row.setWeChatMessageId(result.messageId());
                row.setState(ACCEPTED);
                applyReceipt(row);
            }
            case UNKNOWN -> row.setState(UNKNOWN);
            case NOT_SENT, REJECTED -> {
                if (row.getAttemptCount() < MAX_ATTEMPTS && canRetry(result)) {
                    row.setState(RETRY);
                    row.setNextAttemptTime(row.getUpdateTime().plusMinutes(row.getAttemptCount()));
                } else {
                    row.setState(FAILED);
                }
            }
        }
        log.info("OA 微信通知处理完成，通知ID={}，状态={}", id, row.getState());
    }

    @Override
    @Transactional
    public void skip(Long id, String reason) {
        var row = notifications.findForUpdate(id).orElseThrow();
        if (row.getState() == SENDING) {
            row.setState(SKIPPED);
            row.setResultMessage(reason);
            row.setUpdateTime(LocalDateTime.now());
        }
    }

    @Override
    @Transactional
    public void recordReceipt(String messageId, boolean delivered) {
        if (StringUtils.isBlank(appId) || receipts.findByAppIdAndWeChatMessageId(appId, messageId).isPresent()) {
            return;
        }
        var receipt = new WeChatNotificationReceipt();
        receipt.setAppId(appId);
        receipt.setWeChatMessageId(messageId);
        receipt.setDelivered(delivered);
        receipt.setCreateTime(LocalDateTime.now());
        receipts.save(receipt);
    }

    @Override
    @Transactional
    public void reconcile() {
        LocalDateTime now = LocalDateTime.now();
        notifications.expireSending(appId, SENDING, UNKNOWN, now.minusMinutes(5), now, "发送中断，结果待核对");
        for (Long id : notifications.findAcceptedWithReceipt(appId, ACCEPTED, PageRequest.of(0, SEND_BATCH_SIZE))) {
            notifications.findForUpdate(id).filter(row -> row.getState() == ACCEPTED).ifPresent(this::applyReceipt);
        }
    }

    private WeChatNotification saveEvent(WeChatNotificationEvent event) {
        return notifications.findByAppIdAndEventKeyAndUserId(appId, event.eventKey(), event.userId())
                .orElseGet(() -> {
                    var row = new WeChatNotification();
                    row.setAppId(appId);
                    row.setEventKey(event.eventKey());
                    row.setUserId(event.userId());
                    row.setKind(event.kind());
                    row.setSourceId(event.sourceId());
                    row.setProcessKey(event.processKey());
                    row.setProcessName(StringUtils.left(event.processName(), 100));
                    row.setTaskName(StringUtils.left(event.taskName(), 100));
                    row.setBusinessId(StringUtils.left(event.businessId(), 64));
                    row.setCreateTime(LocalDateTime.now());
                    row.setUpdateTime(row.getCreateTime());
                    row.setNextAttemptTime(row.getCreateTime());
                    row.setState(PENDING);
                    return notifications.save(row);
                });
    }

    private WeChatNotificationStatus status(WeChatNotification row) {
        return new WeChatNotificationStatus(row.getId(), row.getState(), row.getWeChatErrorCode(), row.getResultMessage());
    }

    private boolean enabled(Kind kind) {
        return kind == Kind.TEST_COPY ? properties.isTestEnabled() : properties.isEnabled();
    }

    /** 同一员工对同一待办只接收一次，包含候选提醒和转回同一员工的情况。 */
    private boolean hasEarlierTodoSend(WeChatNotification row, LocalDateTime now) {
        var previousStates = notifications.findEarlierTodoSendStates(appId, row.getSourceId(), row.getUserId(),
                row.getId(), List.of(Kind.TODO, Kind.TODO_CANDIDATE), List.of(SENDING, ACCEPTED, DELIVERED, UNKNOWN));
        if (previousStates.isEmpty()) {
            return false;
        }
        if (previousStates.stream().anyMatch(state -> state != SENDING)) {
            row.setState(SKIPPED);
            row.setResultMessage("该员工的待办提醒已受理或发送结果待核对");
            row.setUpdateTime(now);
        } else {
            row.setNextAttemptTime(now.plusSeconds(15));
        }
        return true;
    }

    private boolean canRetry(SendResult result) {
        return switch (result.status()) {
            case NOT_SENT -> true;
            case REJECTED -> Integer.valueOf(-1).equals(result.weChatErrorCode())
                    || Integer.valueOf(45009).equals(result.weChatErrorCode());
            default -> false;
        };
    }

    private void applyReceipt(WeChatNotification row) {
        receipts.findByAppIdAndWeChatMessageId(appId, row.getWeChatMessageId()).ifPresent(receipt -> {
            row.setState(receipt.isDelivered() ? DELIVERED : FAILED);
            row.setResultMessage(receipt.isDelivered() ? "微信已确认送达" : "微信回执确认发送失败");
            row.setUpdateTime(LocalDateTime.now());
        });
    }
}
