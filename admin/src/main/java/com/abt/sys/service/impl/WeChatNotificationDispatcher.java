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
import com.abt.wf.model.WorkflowSummary;
import com.abt.wf.repository.WorkflowTodoRepository;
import com.abt.wf.repository.WorkflowTodoRepository.NotificationDetails;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.List;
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
    private static final String TEMPLATE_TITLE = "审批申请待处理提醒";

    private final WeChatNotificationService notifications;
    private final WeChatOfficialAccountMessageService messages;
    private final WeChatNotificationProperties properties;
    private final TaskService tasks;
    private final WorkflowTodoRepository workflowDocuments;
    private final ObjectMapper objectMapper;
    private final TaskExecutor executor;
    private final AtomicBoolean running = new AtomicBoolean();

    public WeChatNotificationDispatcher(WeChatNotificationService notifications, WeChatOfficialAccountMessageService messages,
            WeChatNotificationProperties properties, TaskService tasks, WorkflowTodoRepository workflowDocuments,
            ObjectMapper objectMapper,
            @Qualifier("weChatNotificationExecutor") TaskExecutor executor) {
        this.notifications = notifications;
        this.messages = messages;
        this.properties = properties;
        this.tasks = tasks;
        this.workflowDocuments = workflowDocuments;
        this.objectMapper = objectMapper;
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
        String summaryJson = delivery.workflowSummary();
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
                var variables = tasks.getVariables(event.sourceId(), List.of(VAR_KEY_ENTITY, WorkflowSummary.VARIABLE));
                Object entityId = variables.get(VAR_KEY_ENTITY);
                businessId = entityId == null ? null : entityId.toString();
                if (variables.get(WorkflowSummary.VARIABLE) instanceof String snapshot) {
                    summaryJson = snapshot;
                }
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
        NotificationDetails details;
        try {
            details = findNotificationDetails(delivery.id(), event.processKey(), businessId, summaryJson);
        } catch (RuntimeException ex) {
            log.error("微信通知读取业务单据失败，通知ID={}，异常类型={}", delivery.id(), ex.getClass().getSimpleName());
            notifications.finish(delivery.id(), new SendResult(NOT_SENT, null, null, "读取业务单据失败"));
            return;
        }
        var request = new TemplateMessage(delivery.openId(), template.getId(),
                templateData(template, delivery, type, businessId, todo, details),
                miniProgram(delivery, type, businessId, todo));
        notifications.finish(delivery.id(), messages.sendTemplateMessage(request));
    }

    /** 优先使用提交时的快照，缺失时按流程类型和单据主键补查业务字段。 */
    private NotificationDetails findNotificationDetails(Long notificationId, String processKey, String businessId,
                                                         String summaryJson) {
        WorkflowSummary summary = null;
        if (StringUtils.isNotBlank(summaryJson)) {
            try {
                summary = objectMapper.readValue(summaryJson, WorkflowSummary.class);
            } catch (JsonProcessingException ex) {
                log.warn("微信通知摘要无法读取，通知ID={}", notificationId);
            }
        }
        String applicant = summary == null ? null : cleanText(summary.applicantName());
        String subject = summary != null && workflowDocuments.hasSubjectInSummary(processKey)
                ? cleanText(summary.reason()) : null;
        if ((applicant == null || subject == null) && StringUtils.isNotBlank(businessId)) {
            NotificationDetails document = workflowDocuments.findNotificationDetails(processKey, businessId);
            if (document != null) {
                applicant = StringUtils.defaultString(applicant, cleanText(document.applicantName()));
                subject = StringUtils.defaultString(subject, cleanText(document.subject()));
            }
        }
        return new NotificationDetails(applicant, subject);
    }

    private Map<String, String> templateData(WeChatNotificationProperties.Template template, Delivery delivery,
            WorkflowNotificationType type, String businessId, boolean todo, NotificationDetails details) {
        var event = delivery.event();
        Map<String, String> data = new LinkedHashMap<>();
        template.getFields().forEach((key, field) -> {
            String value = switch (field) {
                case TITLE -> TEMPLATE_TITLE;
                case PROCESS_NAME -> type == null ? StringUtils.defaultIfBlank(event.processName(), "未记录流程名称") : type.name();
                case TASK_NAME -> StringUtils.defaultIfBlank(event.taskName(), "未记录审批节点");
                case BUSINESS_ID -> StringUtils.defaultIfBlank(businessId, event.sourceId());
                case EVENT_TIME -> EVENT_TIME.format(delivery.createTime());
                case APPLICANT_NAME -> StringUtils.defaultIfBlank(details.applicantName(), "未记录申请人");
                case APPROVAL_SUBJECT -> StringUtils.defaultIfBlank(details.subject(), "未记录审批事项");
                case APPROVAL_TYPE -> todo ? "待办审批" : "流程抄送";
            };
            data.put(key, key.startsWith("thing") ? thingValue(value) : value);
        });
        return data;
    }

    private static String cleanText(String value) {
        return value == null ? null : StringUtils.trimToNull(value.replaceAll("[\\p{Z}\\p{Cc}]+", " "));
    }

    /** 保持单行，并在微信的长度上限处避免截断代理对。 */
    private static String thingValue(String value) {
        String text = StringUtils.defaultString(cleanText(value), "未记录");
        int end = Math.min(text.length(), 20);
        if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return text.substring(0, end).stripTrailing();
    }

    private MiniProgram miniProgram(Delivery delivery, WorkflowNotificationType type, String businessId, boolean todo) {
        String appId = properties.getMiniProgramAppId();
        if (StringUtils.isBlank(appId)) {
            return null;
        }
        if (todo) {
            return new MiniProgram(appId, LIST_PAGE);
        }
        String page = LIST_PAGE + "?tab=copy";
        if (type != null && StringUtils.isNotBlank(businessId)) {
            page = DETAIL_PAGE + "?id=" + UriUtils.encode(businessId, UTF_8) + "&type=" + type.miniProgramType();
            page += "&copyInbox=1&copyMessageId=" + UriUtils.encode(delivery.event().sourceId(), UTF_8);
        }
        return new MiniProgram(appId, page);
    }
}
