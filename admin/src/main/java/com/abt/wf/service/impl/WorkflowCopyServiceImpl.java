package com.abt.wf.service.impl;

import com.abt.common.util.JsonUtil;
import com.abt.common.util.TokenUtil;
import com.abt.sys.exception.BusinessException;
import com.abt.sys.model.entity.SystemMessage;
import com.abt.sys.repository.EmployeeRepository;
import com.abt.sys.repository.SystemMessageRepository;
import com.abt.sys.service.SystemMessageService;
import com.abt.wf.config.WorkflowCopyProperties;
import com.abt.wf.entity.*;
import com.abt.wf.model.WorkflowCopyCandidate;
import com.abt.wf.model.WorkflowCopyModels.*;
import com.abt.wf.model.WorkflowCopyStatus;
import com.abt.wf.model.WorkflowCopyType;
import com.abt.wf.model.WorkflowSummary;
import com.abt.wf.repository.*;
import com.abt.wf.service.WorkflowCopyService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.camunda.bpm.engine.HistoryService;
import org.camunda.bpm.engine.history.HistoricVariableInstance;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.List;
import java.util.Optional;

import static com.abt.sys.config.Constant.SYSTEM_ID;
import static com.abt.sys.config.SystemConstants.SYSMSG_TYPE_ID_COPY;
import static com.abt.sys.config.SystemConstants.STATUS_READ;
import static com.abt.sys.config.SystemConstants.STATUS_UNREAD;
import static com.abt.wf.model.WorkflowCopyStatus.*;

/** 管理财务抄送配置和投递，后台操作使用与审批独立的事务。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WorkflowCopyServiceImpl implements WorkflowCopyService {
    private static final String ADMIN_ROLE = "JS_WF_COPY_ADMIN";
    private static final int BATCH_SIZE = 100;
    private static final List<WorkflowCopyStatus> SENDABLE = List.of(PENDING, RETRY);
    private static final TypeReference<List<String>> RECIPIENT_IDS_TYPE = new TypeReference<>() {};

    private static final TypeReference<Map<String, Object>> COPY_FIELDS_TYPE = new TypeReference<>() {};

    private final WorkflowCopyProperties properties;
    private final WorkflowCopyConfigRepository configs;
    private final WorkflowCopyCaseRepository cases;
    private final WorkflowCopyDeliveryRepository deliveries;
    private final WorkflowCopyCandidateRepository candidates;
    private final EmployeeRepository employees;
    private final SystemMessageService messages;
    private final SystemMessageRepository messageRepository;
    private final HistoryService historyService;

    @Override
    @Transactional(readOnly = true)
    public List<ConfigView> findConfigs() {
        requireAdmin();
        LocalDateTime now = LocalDateTime.now();
        return Arrays.stream(WorkflowCopyType.values()).map(type -> configView(type, effectiveConfig(type, now)))
                .toList();
    }

    @Override
    @Transactional
    public ConfigView saveConfig(ConfigRequest request) {
        String operator = requireAdmin();
        WorkflowCopyType type = WorkflowCopyType.fromKey(request.processKey());
        List<String> userIds = request.userIds().stream().map(String::trim).distinct().toList();
        if (!userIds.isEmpty()) {
            List<String> availableIds = employees.findActiveWorkflowCopyRecipients(userIds).stream()
                    .map(user -> user.getUserid()).distinct().toList();
            if (!availableIds.containsAll(userIds)) {
                throw new BusinessException("抄送人中存在无效、停用或离职账号");
            }
        }
        WorkflowCopyConfig config = new WorkflowCopyConfig();
        config.setProcessKey(type.getKey());
        config.setEffectiveTime(LocalDateTime.now());
        config.setCreateUserId(operator);
        config.setRecipientIds(JsonUtil.convertJson(userIds));
        configs.save(config);
        log.info("财务抄送配置已保存，流程类型={}，版本={}，人数={}", type.getKey(), config.getId(), userIds.size());
        return new ConfigView(type.getKey(), type.getLabel(), config.getId(), config.getEffectiveTime(), userIds);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CaseView> findCases(String processInstanceId, Pageable pageable) {
        requireAdmin();
        Page<WorkflowCopyCase> page = processInstanceId == null ? cases.findAll(pageable)
                : cases.findByProcessInstanceId(processInstanceId, pageable);
        return page.map(row -> new CaseView(row.getProcessInstanceId(), row.getProcessKey(), row.getEntityId(),
                row.getEndTime(), row.getConfigId(), row.getStatus(), row.getFailureCount(),
                row.getLastError(), row.getNextAttemptTime()));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<DeliveryView> findDeliveries(DeliveryQuery filter, Pageable pageable) {
        requireAdmin();
        var from = filter.getSentFrom();
        var to = filter.getSentTo();
        if (from != null && to != null && from.isAfter(to)) {
            throw new BusinessException("发送时间的开始日期不能晚于结束日期");
        }
        var page = deliveries.findPage(StringUtils.trimToNull(filter.getProcessInstanceId()),
                StringUtils.trimToNull(filter.getRecipientId()), containsPattern(filter.getDocumentNo()),
                StringUtils.trimToNull(filter.getProcessKey()), containsPattern(filter.getContent()), filter.getStatus(),
                from == null ? null : from.atStartOfDay(), to == null ? null : to.plusDays(1).atStartOfDay(),
                pageable);
        return page.map(row -> new DeliveryView(row.getId(), row.getProcessInstanceId(), row.getUserId(), row.getStatus(),
                row.getFailureCount(), row.getLastAttemptTime(), row.getNextAttemptTime(), row.getLastError(),
                row.getSentTime(), row.getMessageId(), row.getRecipientName(), row.getDocumentNo(),
                row.getProcessKey(), WorkflowCopyType.findByKey(row.getProcessKey()).map(WorkflowCopyType::getLabel)
                        .orElse(row.getProcessKey()), row.getContent()));
    }

    private String containsPattern(String value) {
        String text = StringUtils.trimToNull(value);
        if (text == null) {
            return null;
        }
        return "%" + text.replace("!", "!!").replace("%", "!%").replace("_", "!_").replace("[", "![") + "%";
    }

    @Override
    @Transactional(readOnly = true)
    public Page<MessageView> findMessages(boolean unreadOnly, String processKey, Pageable pageable) {
        PageRequest page = PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), BATCH_SIZE),
                Sort.by(Sort.Direction.DESC, "createTime", "id"));
        List<Integer> statuses = unreadOnly ? List.of(STATUS_UNREAD) : List.of(STATUS_UNREAD, STATUS_READ);
        String userId = TokenUtil.getUseridFromAuthToken();
        var records = messageRepository.findCopyPage(userId, SYSMSG_TYPE_ID_COPY, statuses,
                StringUtils.trimToNull(processKey), page);
        var snapshots = findSnapshots(userId, records.getContent());
        return records.map(message -> messageView(message, snapshots.get(message.getId())));
    }

    @Override
    @Transactional(readOnly = true)
    public List<MessageView> findMessagesByIds(List<String> ids) {
        if (ids.isEmpty()) return List.of();
        if (ids.size() > BATCH_SIZE) throw new BusinessException("一次最多查询100条抄送消息");
        String userId = TokenUtil.getUseridFromAuthToken();
        var records = messageRepository.findByIdInAndToIdAndTypeIdAndToStatusIn(ids, userId,
                SYSMSG_TYPE_ID_COPY, List.of(STATUS_UNREAD, STATUS_READ));
        var snapshots = findSnapshots(userId, records);
        return records.stream().map(message -> messageView(message, snapshots.get(message.getId()))).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public UnreadCountView findUnreadCount() {
        List<ProcessUnreadCount> counts = messageRepository.countCopyUnreadByProcess(TokenUtil.getUseridFromAuthToken(),
                        SYSMSG_TYPE_ID_COPY, STATUS_UNREAD).stream()
                .map(row -> new ProcessUnreadCount(row.getProcessKey(), row.getUnreadCount())).toList();
        return new UnreadCountView(counts.stream().mapToLong(ProcessUnreadCount::unreadCount).sum(), counts);
    }

    @Override
    @Transactional
    public void readMessage(String id) {
        String userId = TokenUtil.getUseridFromAuthToken();
        int updated = messageRepository.readCopy(id, userId, SYSMSG_TYPE_ID_COPY, STATUS_UNREAD, STATUS_READ,
                LocalDateTime.now());
        if (updated == 0 && !messageRepository.existsByIdAndToIdAndTypeIdAndToStatus(id, userId,
                SYSMSG_TYPE_ID_COPY, STATUS_READ)) {
            throw new BusinessException("抄送消息不存在");
        }
    }

    private Map<String, WorkflowCopyCase> findSnapshots(String userId, List<SystemMessage> records) {
        var ids = records.stream().map(SystemMessage::getId).filter(Objects::nonNull).toList();
        Map<String, WorkflowCopyCase> snapshots = new HashMap<>();
        if (!ids.isEmpty()) {
            cases.findMessageSnapshots(userId, ids).forEach(row -> snapshots.put(row.getMessageId(), row.getCopyCase()));
        }
        return snapshots;
    }

    private MessageView messageView(SystemMessage message, WorkflowCopyCase snapshot) {
        String label = WorkflowCopyType.findByKey(message.getService()).map(WorkflowCopyType::getLabel).orElse(null);
        var extra = snapshot == null ? Map.<String, Object>of() : copyFields(snapshot);
        WorkflowSummary summary = snapshot == null ? readLegacySummary(message)
                : WorkflowSummary.fromCase(snapshot, label, department(extra));
        String content = summary == null ? message.getContent() : summary.approvedCopyContent(label);
        return new MessageView(message.getId(), message.getService(), message.getEntityId(), message.getTitle(),
                content, message.getToStatus(), message.getCreateTime(), message.getHref(), message.getReadTime(),
                summary, extra);
    }

    private WorkflowSummary readLegacySummary(SystemMessage message) {
        if (StringUtils.isNotBlank(message.getWorkflowSummary())) {
            try {
                return (WorkflowSummary) JsonUtil.toObject(message.getWorkflowSummary(), WorkflowSummary.class);
            } catch (JsonProcessingException ex) {
                log.error("无法读取抄送摘要，消息ID={}", message.getId());
            }
        }
        return null;
    }

    private Map<String, Object> copyFields(WorkflowCopyCase copyCase) {
        try {
            return Optional.ofNullable(JsonUtil.toObject(copyCase.getContent(), COPY_FIELDS_TYPE)).orElseGet(Map::of);
        } catch (BusinessException ex) {
            log.warn("无法读取抄送附加字段，流程实例ID={}", copyCase.getProcessInstanceId());
            return Map.of();
        }
    }

    private String department(Map<String, Object> fields) {
        return fields.get("departmentName") instanceof String name ? name : null;
    }

    @Override
    @Transactional
    public void retryDelivery(Long taskId) {
        requireAdmin();
        WorkflowCopyDelivery task = deliveries.findForUpdate(taskId)
                .orElseThrow(() -> new BusinessException("抄送任务不存在"));
        if (task.getStatus() != RETRY && task.getStatus() != BLOCKED) {
            throw new BusinessException("仅可重发失败或待人工处理的抄送");
        }
        task.setStatus(RETRY);
        task.setNextAttemptTime(LocalDateTime.now());
        log.info("财务抄送已安排人工重发，任务ID={}", taskId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WorkflowCopyCandidate> findCandidate(WorkflowCopyType type, String processInstanceId, String entityId) {
        return candidates.findOne(type, properties.getEnabledFrom(), processInstanceId, entityId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkflowCopyCandidate> findUnprocessed(WorkflowCopyType type) {
        return candidates.findUnprocessed(type, properties.getEnabledFrom(), BATCH_SIZE);
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> findDueCases() {
        return cases.findDue(List.of(RETRY), LocalDateTime.now(), PageRequest.ofSize(BATCH_SIZE));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> findDueDeliveries() {
        return deliveries.findDue(SENDABLE, LocalDateTime.now(), PageRequest.ofSize(BATCH_SIZE));
    }

    @Override
    @Transactional
    public List<Long> generate(WorkflowCopyType type, WorkflowCopyCandidate candidate) {
        String instanceId = candidate.processInstanceId();
        if (cases.existsById(instanceId)) {
            return List.of();
        }
        WorkflowCopyCase copyCase = createCase(type, candidate);
        candidates.insertCase(copyCase);
        return generateTasks(copyCase);
    }

    @Override
    @Transactional
    public List<Long> retryGeneration(String processInstanceId) {
        WorkflowCopyCase copyCase = cases.findForUpdate(processInstanceId).orElse(null);
        if (!generationDue(copyCase)) {
            return List.of();
        }
        return generateTasks(copyCase);
    }

    @Override
    @Transactional
    public void recordGenerationFailure(WorkflowCopyType type, WorkflowCopyCandidate candidate, String error) {
        if (cases.existsById(candidate.processInstanceId())) {
            return;
        }
        WorkflowCopyCase copyCase = createCase(type, candidate);
        markGenerationFailure(copyCase, error);
        candidates.insertCase(copyCase);
    }

    @Override
    @Transactional
    public void recordGenerationFailure(String processInstanceId, String error) {
        cases.findForUpdate(processInstanceId).filter(this::generationDue)
                .ifPresent(copyCase -> markGenerationFailure(copyCase, error));
    }

    @Override
    @Transactional
    public void send(Long taskId) {
        WorkflowCopyDelivery task = deliveries.findForUpdate(taskId).orElse(null);
        if (!deliveryDue(task)) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        task.setLastAttemptTime(now);
        var user = employees.findActiveWorkflowCopyRecipients(List.of(task.getUserId())).stream().findFirst();
        if (user.isEmpty()) {
            task.setStatus(BLOCKED);
            task.setNextAttemptTime(null);
            task.setLastError("收件人已停用、离职或不存在");
            log.warn("财务抄送需人工处理，流程实例ID={}，任务ID={}", task.getMainId(), taskId);
            return;
        }
        WorkflowCopyCase copyCase = cases.findById(task.getMainId()).orElseThrow();
        WorkflowCopyType type = WorkflowCopyType.fromKey(copyCase.getProcessKey());
        WorkflowSummary summary = copyCase.getContent() == null ? null
                : WorkflowSummary.fromCase(copyCase, type.getLabel(), department(copyFields(copyCase)));
        String content = summary == null ? type.getLabel() + "已审批通过并办结，单据 ID：" + copyCase.getEntityId()
                : summary.approvedCopyContent(type.getLabel());
        var message = messages.createDefaultCopyMessage(task.getUserId(), user.get().getName(), "", content, type.getKey());
        message.setTitle("抄送提醒");
        message.setEntityId(copyCase.getEntityId());
        if (summary != null) {
            message.setWorkflowSummary(JsonUtil.convertJson(summary));
        } else {
            HistoricVariableInstance previous = historyService.createHistoricVariableInstanceQuery()
                    .processInstanceId(copyCase.getProcessInstanceId()).variableName(WorkflowSummary.VARIABLE)
                    .disableCustomObjectDeserialization().singleResult();
            if (previous != null && previous.getValue() instanceof String value) {
                message.setWorkflowSummary(value);
                message.setContent(messageView(message, null).content());
            }
        }
        messages.sendMessage(message);
        task.setStatus(SENT);
        task.setMessageId(message.getId());
        task.setSentTime(now);
        task.setNextAttemptTime(null);
        task.setLastError(null);
    }

    @Override
    @Transactional
    public void recordDeliveryFailure(Long taskId, String error) {
        deliveries.findForUpdate(taskId).filter(this::deliveryDue).ifPresent(task -> {
            LocalDateTime now = LocalDateTime.now();
            task.setFailureCount(task.getFailureCount() + 1);
            task.setStatus(RETRY);
            task.setLastError(error);
            task.setLastAttemptTime(now);
            task.setNextAttemptTime(now.plusSeconds(retrySeconds(task.getFailureCount())));
        });
    }

    private List<Long> generateTasks(WorkflowCopyCase copyCase) {
        WorkflowCopyType type = WorkflowCopyType.fromKey(copyCase.getProcessKey());
        if (copyCase.getContent() == null) captureSnapshot(copyCase, type);
        WorkflowCopyConfig config = effectiveConfig(type, copyCase.getEndTime());
        List<String> recipients = recipients(config);
        copyCase.setConfigId(config == null ? null : config.getId());
        copyCase.setStatus(recipients.isEmpty() ? SKIPPED : READY);
        copyCase.setLastError(null);
        copyCase.setNextAttemptTime(null);
        LocalDateTime now = LocalDateTime.now();
        return deliveries.saveAll(recipients.stream().map(userId -> {
            WorkflowCopyDelivery task = new WorkflowCopyDelivery();
            task.setMainId(copyCase.getProcessInstanceId());
            task.setUserId(userId);
            task.setStatus(PENDING);
            task.setNextAttemptTime(now);
            return task;
        }).toList()).stream().map(WorkflowCopyDelivery::getId).toList();
    }

    private void captureSnapshot(WorkflowCopyCase copyCase, WorkflowCopyType type) {
        WorkflowBase document = candidates.findDocument(type, copyCase.getEntityId());
        WorkflowSummary snapshot = WorkflowSummary.from(document);
        if (snapshot == null) throw new BusinessException("办结单据不存在，无法生成抄送快照");
        copyCase.setReason(snapshot.reason());
        copyCase.setAmount(snapshot.amount());
        copyCase.setApplyName(snapshot.applicantName());
        copyCase.setApplyTime(document.getCreateDate());
        copyCase.setContent(JsonUtil.convertJson(WorkflowSummary.copyFields(document)));
    }

    private WorkflowCopyCase createCase(WorkflowCopyType type, WorkflowCopyCandidate candidate) {
        WorkflowCopyCase copyCase = new WorkflowCopyCase();
        copyCase.setProcessInstanceId(candidate.processInstanceId());
        copyCase.setProcessKey(type.getKey());
        copyCase.setEntityId(candidate.entityId());
        copyCase.setEndTime(candidate.endTime());
        copyCase.setStatus(PENDING);
        return copyCase;
    }

    private WorkflowCopyConfig effectiveConfig(WorkflowCopyType type, LocalDateTime time) {
        return configs.findFirstByProcessKeyAndEffectiveTimeLessThanEqualOrderByEffectiveTimeDescIdDesc(
                type.getKey(), time).orElse(null);
    }

    private ConfigView configView(WorkflowCopyType type, WorkflowCopyConfig config) {
        return new ConfigView(type.getKey(), type.getLabel(), config == null ? null : config.getId(),
                config == null ? null : config.getEffectiveTime(), recipients(config));
    }

    private List<String> recipients(WorkflowCopyConfig config) {
        return config == null ? List.of() : JsonUtil.toObject(config.getRecipientIds(), RECIPIENT_IDS_TYPE);
    }

    private boolean generationDue(WorkflowCopyCase copyCase) {
        return copyCase != null && copyCase.getStatus() == RETRY
                && !copyCase.getNextAttemptTime().isAfter(LocalDateTime.now());
    }

    private boolean deliveryDue(WorkflowCopyDelivery task) {
        return task != null && SENDABLE.contains(task.getStatus())
                && !task.getNextAttemptTime().isAfter(LocalDateTime.now());
    }

    private void markGenerationFailure(WorkflowCopyCase copyCase, String error) {
        copyCase.setFailureCount(copyCase.getFailureCount() + 1);
        copyCase.setStatus(RETRY);
        copyCase.setLastError(error);
        copyCase.setNextAttemptTime(LocalDateTime.now().plusSeconds(retrySeconds(copyCase.getFailureCount())));
    }

    private long retrySeconds(int failures) {
        return switch (failures) {
            case 1 -> 10;
            case 2 -> 30;
            case 3 -> 120;
            default -> 900;
        };
    }

    private String requireAdmin() {
        String userId = TokenUtil.getUseridFromAuthToken();
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!SYSTEM_ID.equals(userId) && (authentication == null || authentication.getAuthorities().stream()
                .noneMatch(authority -> ADMIN_ROLE.equals(authority.getAuthority())))) {
            throw new AccessDeniedException("无权管理财务抄送");
        }
        return userId;
    }
}
