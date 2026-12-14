package com.abt.sys.service.impl;

import com.abt.sys.config.WeChatNotificationProperties;
import com.abt.sys.model.dto.WeChatNotificationEvent;
import com.abt.sys.model.dto.WeChatNotificationEvent.Kind;
import com.abt.sys.service.WeChatNotificationService;
import com.abt.sys.service.WeChatOfficialAccountMessageService;
import com.abt.sys.service.WeChatOfficialAccountMessageService.SendResult;
import com.abt.sys.service.WeChatOfficialAccountMessageService.SendStatus;
import com.abt.sys.service.WeChatOfficialAccountMessageService.TemplateMessage;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.task.TaskQuery;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 验证队列事件到微信模板请求的映射和待办有效性校验。 */
class WeChatNotificationDispatcherTest {
    private final WeChatNotificationService notifications = mock(WeChatNotificationService.class);
    private final WeChatOfficialAccountMessageService messages = mock(WeChatOfficialAccountMessageService.class);
    private final TaskService tasks = mock(TaskService.class);
    private final WeChatNotificationProperties properties = new WeChatNotificationProperties();
    private final WeChatNotificationDispatcher dispatcher =
            new WeChatNotificationDispatcher(notifications, messages, properties, tasks, Runnable::run);

    @Test
    void buildsTemplateAndRoutesToTheExistingCopyDetail() {
        properties.setTestEnabled(true);
        properties.setMiniProgramAppId("wx-mini");
        properties.getCopy().setId("approved-copy-template");
        properties.getCopy().setFields(Map.of("thing1", WeChatNotificationProperties.Field.PROCESS_NAME,
                "time2", WeChatNotificationProperties.Field.EVENT_TIME));
        queued(Kind.TEST_COPY, "msg-1", "purchase", "PUR+ 1");
        var result = new SendResult(SendStatus.ACCEPTED, "99", null, "已受理");
        when(messages.sendTemplateMessage(any())).thenReturn(result);

        dispatcher.dispatch();

        var argument = ArgumentCaptor.forClass(TemplateMessage.class);
        verify(messages).sendTemplateMessage(argument.capture());
        var message = argument.getValue();
        assertEquals("bound-openid", message.openId());
        assertEquals("approved-copy-template", message.templateId());
        assertEquals("采购申请", message.data().get("thing1"));
        assertEquals("2026-12-08 10:30", message.data().get("time2"));
        assertEquals("pages/internal/oa-finance/oa-detail/index?id=PUR%2B%201&type=purchase&copyInbox=1&copyMessageId=msg-1",
                message.miniProgram().pagePath());
        verify(notifications).finish(1L, result);
    }

    @Test
    void skipsATaskThatIsNoLongerAvailableToTheCandidate() {
        properties.setEnabled(true);
        queued(Kind.TODO_CANDIDATE, "task-1", "invOffset", null);
        TaskQuery query = mock(TaskQuery.class, RETURNS_SELF);
        when(tasks.createTaskQuery()).thenReturn(query);

        dispatcher.dispatch();

        verify(query).taskUnassigned();
        verify(query).taskCandidateUser("employee");
        verify(notifications).skip(eq(1L), anyString());
        verifyNoInteractions(messages);
    }

    private void queued(Kind kind, String sourceId, String processKey, String businessId) {
        var event = new WeChatNotificationEvent(kind, sourceId, "event-1", "employee", processKey,
                null, null, businessId);
        when(notifications.findDue()).thenReturn(List.of(1L));
        when(notifications.claim(1L)).thenReturn(Optional.of(new WeChatNotificationService.Delivery(
                1L, "bound-openid", event, LocalDateTime.of(2026, 12, 8, 10, 30))));
    }
}
