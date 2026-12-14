package com.abt.wf.service.impl;

import com.abt.common.util.JsonUtil;
import com.abt.common.util.TokenUtil;
import com.abt.sys.exception.BusinessException;
import com.abt.sys.model.entity.SystemMessage;
import com.abt.sys.repository.SystemMessageRepository;
import com.abt.wf.entity.InvoiceOffset;
import com.abt.wf.model.WorkflowSummary;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.time.LocalDateTime;
import java.util.List;

import static com.abt.sys.config.SystemConstants.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 验证抄送收件箱保留历史消息，并按当前收件人处理查看状态。 */
class WorkflowCopyInboxTest {
    private final SystemMessageRepository messages = mock(SystemMessageRepository.class);
    private final WorkflowCopyServiceImpl service = new WorkflowCopyServiceImpl(null, null, null, null,
            null, null, null, messages, null);

    @Test
    void returnsSnapshotAndLegacyMessagesInFilteredPage() {
        var snapshotMessage = new SystemMessage();
        var invoice = new InvoiceOffset();
        invoice.setProcessInstanceId("process-1");
        invoice.setTitle("冲账申请");
        invoice.setInvoiceAmount(125.5);
        snapshotMessage.setWorkflowSummary(JsonUtil.convertJson(WorkflowSummary.from(invoice)));
        var legacy = new SystemMessage();
        legacy.setContent("原抄送文案");
        var sortedPage = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createTime", "id"));
        when(messages.findCopyPage("employee", SYSMSG_TYPE_ID_COPY, List.of(STATUS_UNREAD), "invOffset", sortedPage))
                .thenReturn(new PageImpl<>(List.of(snapshotMessage, legacy)));

        try (var token = mockStatic(TokenUtil.class)) {
            token.when(TokenUtil::getUseridFromAuthToken).thenReturn("employee");
            var page = service.findMessages(true, "invOffset", PageRequest.of(0, 20));

            assertEquals("冲账申请", page.getContent().get(0).summary().reason());
            assertEquals("125.5", page.getContent().get(0).summary().amount().toPlainString());
            assertEquals("原抄送文案", page.getContent().get(1).content());
            assertNull(page.getContent().get(1).summary());
        }
    }

    @Test
    void allowsRepeatedReadOnlyForTheRecipient() {
        when(messages.readCopy(eq("mine"), eq("employee"), eq(SYSMSG_TYPE_ID_COPY),
                eq(STATUS_UNREAD), eq(STATUS_READ), any(LocalDateTime.class))).thenReturn(1, 0);
        when(messages.existsByIdAndToIdAndTypeIdAndToStatus("mine", "employee", SYSMSG_TYPE_ID_COPY, STATUS_READ))
                .thenReturn(true);

        try (var token = mockStatic(TokenUtil.class)) {
            token.when(TokenUtil::getUseridFromAuthToken).thenReturn("employee");
            assertDoesNotThrow(() -> service.readMessage("mine"));
            assertDoesNotThrow(() -> service.readMessage("mine"));
            assertThrows(BusinessException.class, () -> service.readMessage("someone-elses"));
        }
    }
}
