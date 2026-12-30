package com.abt.sys.service.impl;

import com.abt.sys.config.WeChatNotificationProperties;
import com.abt.sys.model.dto.WeChatNotificationEvent;
import com.abt.sys.model.dto.WeChatNotificationEvent.Kind;
import com.abt.sys.model.dto.WeChatNotificationStatus.State;
import com.abt.sys.model.entity.EmployeeInfo;
import com.abt.sys.model.entity.SystemMessage;
import com.abt.sys.model.entity.WeChatNotification;
import com.abt.sys.model.entity.WeChatNotificationReceipt;
import com.abt.sys.model.entity.WeChatOfficialAccountBinding;
import com.abt.sys.repository.*;
import com.abt.sys.service.WeChatOfficialAccountMessageService.SendResult;
import com.abt.sys.service.WeChatOfficialAccountMessageService.SendStatus;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.abt.sys.model.dto.WeChatNotificationStatus.State.*;
import static com.abt.sys.config.SystemConstants.SYSMSG_TYPE_ID_COPY;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 微信通知去重、抢占、重试和回执的状态处理。 */
class WeChatNotificationServiceImplTest {
    private final WeChatNotificationProperties properties = new WeChatNotificationProperties();
    private final WeChatNotificationRepository notifications = mock(WeChatNotificationRepository.class);
    private final WeChatNotificationReceiptRepository receipts = mock(WeChatNotificationReceiptRepository.class);
    private final WeChatOfficialAccountBindingRepository bindings = mock(WeChatOfficialAccountBindingRepository.class);
    private final EmployeeRepository employees = mock(EmployeeRepository.class);
    private final SystemMessageRepository messages = mock(SystemMessageRepository.class);
    private final WeChatNotificationServiceImpl service = new WeChatNotificationServiceImpl(properties, notifications,
            receipts, bindings, employees, messages, "wx-oa");

    @Test
    void keepsOneNotificationForTheSameCopyAndRecipient() {
        properties.setEnabled(true);
        var event = new WeChatNotificationEvent(Kind.COPY, "msg-1", "COPY:msg-1", "employee",
                "purchase", null, null, "purchase-1");
        when(notifications.findByAppIdAndEventKeyAndUserId("wx-oa", event.eventKey(), event.userId()))
                .thenReturn(Optional.empty(), Optional.of(row(PENDING)));
        service.enqueue(event);
        service.enqueue(event);
        verify(notifications).save(argThat(row -> row.getEventKey().equals("COPY:msg-1")
                && row.getUserId().equals("employee") && row.getState() == PENDING));
    }

    @Test
    void doesNotSendAnOlderAssignmentAfterReassignment() {
        properties.setEnabled(true);
        var row = row(PENDING);
        row.setKind(Kind.TODO);
        row.setSourceId("task-1");
        when(notifications.findForUpdate(1L)).thenReturn(Optional.of(row));
        when(notifications.existsByAppIdAndKindAndSourceIdAndIdGreaterThan("wx-oa", Kind.TODO, "task-1", 1L))
                .thenReturn(true);
        assertTrue(service.claim(1L).isEmpty());
        assertEquals(SKIPPED, row.getState());
        verifyNoInteractions(bindings);
    }

    @Test
    void carriesTheRecipientsStoredCopySnapshotIntoTheDelivery() {
        properties.setEnabled(true);
        var row = row(PENDING);
        row.setKind(Kind.COPY);
        row.setUserId("employee");
        row.setSourceId("msg-1");
        var binding = new WeChatOfficialAccountBinding();
        binding.setOpenId("bound-openid");
        var message = new SystemMessage();
        message.setWorkflowSummary("{\"applicantName\":\"测试申请人\"}");
        when(notifications.findForUpdate(1L)).thenReturn(Optional.of(row));
        when(bindings.findByAppIdAndUserIdAndFollowedTrue("wx-oa", "employee")).thenReturn(Optional.of(binding));
        when(employees.findActiveWorkflowCopyRecipients(List.of("employee"))).thenReturn(List.of(new EmployeeInfo()));
        when(messages.findByIdAndToIdAndTypeIdAndToStatusIn(eq("msg-1"), eq("employee"), eq(SYSMSG_TYPE_ID_COPY), anyList()))
                .thenReturn(Optional.of(message));

        var delivery = service.claim(1L).orElseThrow();

        assertEquals(message.getWorkflowSummary(), delivery.workflowSummary());
        assertEquals(SENDING, row.getState());
    }

    @Test
    void skipsAnotherAssignmentOfTheSameTaskToAnAlreadyNotifiedEmployee() {
        properties.setEnabled(true);
        var row = row(PENDING);
        row.setKind(Kind.TODO);
        row.setSourceId("task-1");
        row.setUserId("employee");
        when(notifications.findForUpdate(1L)).thenReturn(Optional.of(row));
        when(bindings.findByAppIdAndUserIdAndFollowedTrue("wx-oa", "employee"))
                .thenReturn(Optional.of(new WeChatOfficialAccountBinding()));
        when(employees.findActiveWorkflowCopyRecipients(List.of("employee")))
                .thenReturn(List.of(new EmployeeInfo()));
        when(notifications.findEarlierTodoSendStates("wx-oa", "task-1", "employee", 1L,
                List.of(Kind.TODO, Kind.TODO_CANDIDATE), List.of(SENDING, ACCEPTED, DELIVERED, UNKNOWN)))
                .thenReturn(List.of(DELIVERED));

        assertTrue(service.claim(1L).isEmpty());
        assertEquals(SKIPPED, row.getState());
    }

    @Test
    void retriesKnownTransientFailuresButKeepsUnknownDeliveryOutOfTheQueue() {
        var row = row(SENDING);
        row.setAttemptCount(1);
        when(notifications.findForUpdate(1L)).thenReturn(Optional.of(row));

        service.finish(1L, new SendResult(SendStatus.REJECTED, null, -1, "微信繁忙"));
        assertEquals(RETRY, row.getState());
        assertTrue(row.getNextAttemptTime().isAfter(row.getUpdateTime()));

        row.setState(SENDING);
        service.finish(1L, new SendResult(SendStatus.UNKNOWN, null, null, "等待核对"));
        assertEquals(UNKNOWN, row.getState());
    }

    @Test
    void appliesAReceiptThatArrivedBeforeTheSendResponseWasRecorded() {
        var row = row(SENDING);
        var receipt = new WeChatNotificationReceipt();
        receipt.setDelivered(true);
        when(notifications.findForUpdate(1L)).thenReturn(Optional.of(row));
        when(receipts.findByAppIdAndWeChatMessageId("wx-oa", "123")).thenReturn(Optional.of(receipt));

        service.finish(1L, new SendResult(SendStatus.ACCEPTED, "123", null, "微信已受理"));

        assertEquals(DELIVERED, row.getState());
        assertEquals("123", row.getWeChatMessageId());
    }

    private WeChatNotification row(State state) {
        var row = new WeChatNotification();
        row.setId(1L);
        row.setAppId("wx-oa");
        row.setState(state);
        row.setNextAttemptTime(LocalDateTime.now().minusSeconds(1));
        return row;
    }
}
