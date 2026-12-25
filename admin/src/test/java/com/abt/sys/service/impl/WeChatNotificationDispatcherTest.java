package com.abt.sys.service.impl;

import com.abt.sys.config.WeChatNotificationProperties;
import com.abt.sys.model.dto.WeChatNotificationEvent;
import com.abt.sys.model.dto.WeChatNotificationEvent.Kind;
import com.abt.sys.service.WeChatNotificationService;
import com.abt.sys.service.WeChatOfficialAccountMessageService;
import com.abt.sys.service.WeChatOfficialAccountMessageService.SendResult;
import com.abt.sys.service.WeChatOfficialAccountMessageService.SendStatus;
import com.abt.sys.service.WeChatOfficialAccountMessageService.TemplateMessage;
import com.abt.wf.model.WorkflowSummary;
import com.abt.wf.repository.WorkflowTodoRepository;
import com.abt.wf.repository.WorkflowTodoRepository.NotificationDetails;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.task.TaskQuery;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.PropertySourcesPlaceholdersResolver;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 验证队列事件到微信模板请求的映射和待办有效性校验。 */
class WeChatNotificationDispatcherTest {
    private static final String TEMPLATE_ID = "s2_7ddsR1kEISqGRGiKynf52KXIDDq-2xwAT6d6VPJA";
    private final WeChatNotificationService notifications = mock(WeChatNotificationService.class);
    private final WeChatOfficialAccountMessageService messages = mock(WeChatOfficialAccountMessageService.class);
    private final TaskService tasks = mock(TaskService.class);
    private final WorkflowTodoRepository workflowDocuments = mock(WorkflowTodoRepository.class);
    private final WeChatNotificationProperties properties = loadProperties();
    private final WeChatNotificationDispatcher dispatcher =
            new WeChatNotificationDispatcher(notifications, messages, properties, tasks,
                    workflowDocuments, new ObjectMapper(), Runnable::run);

    @Test
    void buildsTemplateAndRoutesToTheExistingCopyDetail() {
        properties.setEnabled(true);
        properties.setMiniProgramAppId("wx-mini");
        queued(Kind.COPY, "msg-1", "purchase", "PUR+ 1",
                """
                {"applicantName":"测试申请人甲","reason":"采购清单 3 项"}
                """);
        var result = new SendResult(SendStatus.ACCEPTED, "99", null, "已受理");
        when(messages.sendTemplateMessage(any())).thenReturn(result);

        dispatcher.dispatch();

        var argument = ArgumentCaptor.forClass(TemplateMessage.class);
        verify(messages).sendTemplateMessage(argument.capture());
        var message = argument.getValue();
        assertEquals("bound-openid", message.openId());
        assertEquals(TEMPLATE_ID, message.templateId());
        assertEquals(Map.of("thing7", "采购申请", "thing8", "测试申请人甲",
                "thing18", "未记录审批事项", "thing9", "流程抄送"), message.data());
        assertEquals("pages/internal/oa-finance/oa-detail/index?id=PUR%2B%201&type=purchase&copyInbox=1&copyMessageId=msg-1",
                message.miniProgram().pagePath());
        verify(notifications).finish(1L, result);
    }

    @Test
    void usesTheTodoTemplateAndOpensTheListEvenWithABusinessId() {
        properties.setEnabled(true);
        properties.setMiniProgramAppId("wx-mini");
        queued(Kind.TODO, "task-1", "rbsPay", null, null);
        activeTask(Map.of("entityId", "PAY-123", WorkflowSummary.VARIABLE,
                """
                {"applicantName":"测试申请人乙","reason":"支付测试设备款"}
                """));
        when(workflowDocuments.hasSubjectInSummary("rbsPay")).thenReturn(true);
        var result = new SendResult(SendStatus.ACCEPTED, "100", null, "已受理");
        when(messages.sendTemplateMessage(any())).thenReturn(result);

        dispatcher.dispatch();

        var argument = ArgumentCaptor.forClass(TemplateMessage.class);
        verify(messages).sendTemplateMessage(argument.capture());
        var message = argument.getValue();
        assertEquals(TEMPLATE_ID, message.templateId());
        assertEquals(Map.of("thing7", "款项支付", "thing8", "测试申请人乙",
                "thing18", "支付测试设备款", "thing9", "待办审批"), message.data());
        assertEquals("pages/internal/oa-todo/index", message.miniProgram().pagePath());
        verify(notifications).finish(1L, result);
    }

    @Test
    void usesTheCopySnapshotForAnActualReason() {
        properties.setTestEnabled(true);
        queued(Kind.TEST_COPY, "msg-1", "rbsMulti", "RBS-123",
                """
                {"applicantName":"测试申请人丙","reason":"报销测试交通费"}
                """);
        when(workflowDocuments.hasSubjectInSummary("rbsMulti")).thenReturn(true);

        dispatcher.dispatch();

        verify(messages).sendTemplateMessage(argThat(message ->
                TEMPLATE_ID.equals(message.templateId()) && message.data().equals(Map.of(
                        "thing7", "日常报销", "thing8", "测试申请人丙",
                        "thing18", "报销测试交通费", "thing9", "流程抄送"))));
        verify(workflowDocuments, never()).findNotificationDetails(anyString(), anyString());
    }

    @Test
    void usesRecordedDocumentFieldsForLegacyDataAndLimitsThingValues() {
        properties.setEnabled(true);
        queued(Kind.TODO, "task-1", "rbsInv", null, null);
        activeTask(Map.of("entityId", "INV-123", WorkflowSummary.VARIABLE, "{invalid"));
        when(workflowDocuments.findNotificationDetails("rbsInv", "INV-123"))
                .thenReturn(new NotificationDetails("甲".repeat(19) + "𠮷后缀", "测试\n事项" + "乙".repeat(30)));

        dispatcher.dispatch();

        verify(messages).sendTemplateMessage(argThat(message ->
                "甲".repeat(19).equals(message.data().get("thing8"))
                        && ("测试 事项" + "乙".repeat(15)).equals(message.data().get("thing18"))));
    }

    @Test
    void reportsMissingDataWithoutUsingRecipientOrTaskNameAsSubstitutes() {
        properties.setEnabled(true);
        queued(Kind.TODO, "task-1", "rbsPay", null, null);
        activeTask(Map.of());

        dispatcher.dispatch();

        verify(messages).sendTemplateMessage(argThat(message ->
                "未记录申请人".equals(message.data().get("thing8"))
                        && "未记录审批事项".equals(message.data().get("thing18"))));
    }

    @Test
    void skipsATaskThatIsNoLongerAvailableToTheCandidate() {
        properties.setEnabled(true);
        queued(Kind.TODO_CANDIDATE, "task-1", "invOffset", null, null);
        TaskQuery query = mock(TaskQuery.class, RETURNS_SELF);
        when(tasks.createTaskQuery()).thenReturn(query);

        dispatcher.dispatch();

        verify(query).taskUnassigned();
        verify(query).taskCandidateUser("employee");
        verify(notifications).skip(eq(1L), anyString());
        verifyNoInteractions(messages);
    }

    private void activeTask(Map<String, Object> variables) {
        TaskQuery query = mock(TaskQuery.class, RETURNS_SELF);
        when(tasks.createTaskQuery()).thenReturn(query);
        when(query.count()).thenReturn(1L);
        when(tasks.getVariables(eq("task-1"), anyCollection())).thenReturn(variables);
    }

    private void queued(Kind kind, String sourceId, String processKey, String businessId, String summary) {
        var event = new WeChatNotificationEvent(kind, sourceId, "event-1", "employee", processKey,
                null, null, businessId);
        when(notifications.findDue()).thenReturn(List.of(1L));
        when(notifications.claim(1L)).thenReturn(Optional.of(new WeChatNotificationService.Delivery(
                1L, "bound-openid", event, LocalDateTime.of(2026, 12, 8, 10, 30), summary)));
    }

    private static WeChatNotificationProperties loadProperties() {
        var sources = new MutablePropertySources();
        try {
            new YamlPropertySourceLoader().load("ipms", new ClassPathResource("application.yml"))
                    .forEach(sources::addLast);
        } catch (IOException ex) {
            throw new AssertionError(ex);
        }
        return new Binder(ConfigurationPropertySources.from(sources), new PropertySourcesPlaceholdersResolver(sources))
                .bind("wechat.official-account.notification", WeChatNotificationProperties.class).get();
    }
}
