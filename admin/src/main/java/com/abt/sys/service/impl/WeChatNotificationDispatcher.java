package com.abt.sys.service.impl;

import com.abt.sys.config.WeChatNotificationProperties;
import com.abt.sys.model.dto.WeChatNotificationEvent.Kind;
import com.abt.sys.service.WeChatNotificationService;
import com.abt.sys.service.WeChatNotificationService.Delivery;
import com.abt.sys.service.WeChatOfficialAccountMessageService;
import com.abt.sys.service.WeChatOfficialAccountMessageService.MiniProgram;
import com.abt.sys.service.WeChatOfficialAccountMessageService.SendResult;
import com.abt.sys.service.WeChatOfficialAccountMessageService.TemplateMessage;
import com.abt.wf.model.WorkflowNotificationType;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.camunda.bpm.engine.TaskService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import org.springframework.web.util.UriUtils;

import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.abt.sys.service.WeChatOfficialAccountMessageService.SendStatus.NOT_SENT;
import static com.abt.wf.config.Constants.VAR_KEY_ENTITY;
import static java.nio.charset.StandardCharsets.UTF_8;

/** 从持久化队列发送微信通知，等待外部接口时不持有业务事务。 */
@Component
@Slf4j
public class WeChatNotificationDispatcher {
    private static final DateTimeFormatter EVENT_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String LIST_PAGE = "pages/internal/oa-todo/index";
    private static final String DETAIL_PAGE = "pages/internal/oa-finance/oa-detail/index";

    private final WeChatNotificationService notifications;
    private final WeChatOfficialAccountMessageService messages;
    private final WeChatNotificationProperties properties;
    private final TaskService tasks;
    private final TaskExecutor executor;
    private final AtomicBoolean running = new AtomicBoolean();

    public WeChatNotificationDispatcher(WeChatNotificationService notifications, WeChatOfficialAccountMessageService messages,
            WeChatNotificationProperties properties, TaskService tasks,
            @Qualifier("weChatNotificationExecutor") TaskExecutor executor) {
        this.notifications = notifications;
        this.messages = messages;
        this.properties = properties;
        this.tasks = tasks;
        this.executor = executor;
    }

    @Scheduled(fixedDelayString = "${wechat.official-account.notification.poll-interval-ms:5000}")
    public void dispatch() {
        if ((!properties.isEnabled() && !properties.isTestEnabled()) || !running.compareAndSet(false, true)) {
            return;
        }
        try {
            executor.execute(this::drain);
        } catch (RuntimeException ex) {
            running.set(false);
            log.error("无法调度 OA 微信通知队列", ex);
        }
    }

    private void drain() {
        try {
            notifications.reconcile();
            notifications.findDue().forEach(this::process);
        } catch (RuntimeException ex) {
            log.error("OA 微信通知队列扫描失败", ex);
        } finally {
            running.set(false);
        }
    }

    private void process(Long id) {
        try {
            notifications.claim(id).ifPresent(this::send);
        } catch (RuntimeException ex) {
            log.error("OA 微信通知处理异常，通知ID={}，异常类型={}", id, ex.getClass().getSimpleName());
        }
    }

    private void send(Delivery delivery) {
        var event = delivery.event();
        boolean todo = event.kind().isTodo();
        String businessId = event.businessId();
        if (todo) {
            try {
                var query = tasks.createTaskQuery().taskId(event.sourceId()).active();
                if (event.kind() == Kind.TODO_CANDIDATE) {
                    query.taskUnassigned().taskCandidateUser(event.userId());
                } else {
                    query.taskAssignee(event.userId());
                }
                if (query.count() == 0) {
                    notifications.skip(delivery.id(), "待办已结束或办理人已变更");
                    return;
                }
                Object entityId = tasks.getVariable(event.sourceId(), VAR_KEY_ENTITY);
                businessId = entityId == null ? null : entityId.toString();
            } catch (RuntimeException ex) {
                log.error("待办微信通知读取任务失败，通知ID={}，异常类型={}", delivery.id(), ex.getClass().getSimpleName());
                notifications.finish(delivery.id(), new SendResult(NOT_SENT, null, null, "读取待办失败"));
                return;
            }
        }

        var template = todo ? properties.getTodo() : properties.getCopy();
        if (template == null || StringUtils.isBlank(template.getId()) || template.getFields().isEmpty()) {
            notifications.finish(delivery.id(), new SendResult(NOT_SENT, null, null, "尚未配置 OA 微信通知模板及字段"));
            return;
        }
        var type = WorkflowNotificationType.fromKey(event.processKey());
        var request = new TemplateMessage(delivery.openId(), template.getId(),
                templateData(template, delivery, type, businessId, todo),
                miniProgram(delivery, type, businessId, todo));
        notifications.finish(delivery.id(), messages.sendTemplateMessage(request));
    }

    private Map<String, String> templateData(WeChatNotificationProperties.Template template, Delivery delivery,
            WorkflowNotificationType type, String businessId, boolean todo) {
        var event = delivery.event();
        String title = todo ? "新审批待办" : "流程抄送";
        Map<String, String> data = new LinkedHashMap<>();
        template.getFields().forEach((key, field) -> {
            String value = switch (field) {
                case TITLE -> title;
                case PROCESS_NAME -> type == null ? StringUtils.defaultIfBlank(event.processName(), title) : type.name();
                case TASK_NAME -> StringUtils.defaultIfBlank(event.taskName(), title);
                case BUSINESS_ID -> StringUtils.defaultIfBlank(businessId, event.sourceId());
                case EVENT_TIME -> EVENT_TIME.format(delivery.createTime());
            };
            data.put(key, key.startsWith("thing") ? StringUtils.left(value, 20) : value);
        });
        return data;
    }

    private MiniProgram miniProgram(Delivery delivery, WorkflowNotificationType type, String businessId, boolean todo) {
        String appId = properties.getMiniProgramAppId();
        if (StringUtils.isBlank(appId)) {
            return null;
        }
        String page = todo ? LIST_PAGE : LIST_PAGE + "?tab=copy";
        if (type != null && StringUtils.isNotBlank(businessId)) {
            page = DETAIL_PAGE + "?id=" + UriUtils.encode(businessId, UTF_8) + "&type=" + type.miniProgramType();
            if (!todo) {
                page += "&copyInbox=1&copyMessageId=" + UriUtils.encode(delivery.event().sourceId(), UTF_8);
            }
        }
        return new MiniProgram(appId, page);
    }
}
