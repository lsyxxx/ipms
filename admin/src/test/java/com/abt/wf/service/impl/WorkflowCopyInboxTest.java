package com.abt.wf.service.impl;

import com.abt.common.util.JsonUtil;
import com.abt.common.util.TokenUtil;
import com.abt.sys.exception.BusinessException;
import com.abt.sys.model.entity.SystemMessage;
import com.abt.sys.repository.SystemMessageRepository;
import com.abt.wf.entity.InvoiceOffset;
import com.abt.wf.entity.PayVoucher;
import com.abt.wf.model.WorkflowCopyCandidate;
import com.abt.wf.model.WorkflowCopyType;
import com.abt.wf.repository.WorkflowCopyCandidateRepository;
import com.abt.wf.repository.WorkflowCopyConfigRepository;
import com.abt.wf.repository.WorkflowCopyDeliveryRepository;
import com.abt.wf.entity.WorkflowCopyCase;
import com.abt.wf.repository.WorkflowCopyCaseRepository;
import java.math.BigDecimal;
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
    private final WorkflowCopyCaseRepository cases = mock(WorkflowCopyCaseRepository.class);
    private final WorkflowCopyServiceImpl service = new WorkflowCopyServiceImpl(null, null, cases, null,
            null, null, null, messages, null);

    @Test
    void returnsSnapshotAndLegacyMessagesInFilteredPage() {
        var snapshotMessage = new SystemMessage();
        var invoice = new InvoiceOffset();
        invoice.setProcessInstanceId("process-1");
        invoice.setTitle("冲账申请");
        invoice.setInvoiceAmount(125.5);
        invoice.setCreateUsername("刘宋菀");
        invoice.setCreateDate(LocalDateTime.of(2026, 12, 9, 10, 0));
        snapshotMessage.setService("invOffset");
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
            assertEquals("发票冲账已审批通过。事由：冲账申请；金额：125.5元；申请人：刘宋菀（2026年12月9日）。",
                    page.getContent().get(0).content());
            assertEquals("原抄送文案", page.getContent().get(1).content());
            assertNull(page.getContent().get(1).summary());
        }
    }

    @Test
    void readsTheCaseSnapshotThroughTheRecipientsMessage() {
        var message = new SystemMessage();
        message.setId("copy-1");
        message.setService("rbsPay");
        message.setContent("旧正文");
        message.setEntityId("doc-1");
        var copyCase = new WorkflowCopyCase();
        copyCase.setReason("采购付款");
        copyCase.setAmount(new BigDecimal("1200.0000"));
        copyCase.setApplyName("张三");
        copyCase.setApplyTime(LocalDateTime.of(2026, 12, 9, 10, 0));
        copyCase.setContent("{\"contractName\":\"检测服务合同\"}");
        var row = mock(WorkflowCopyCaseRepository.MessageSnapshot.class);
        when(row.getMessageId()).thenReturn("copy-1");
        when(row.getCopyCase()).thenReturn(copyCase);
        when(messages.findByIdInAndToIdAndTypeIdAndToStatusIn(List.of("copy-1"), "employee",
                SYSMSG_TYPE_ID_COPY, List.of(STATUS_UNREAD, STATUS_READ))).thenReturn(List.of(message));
        when(cases.findMessageSnapshots("employee", List.of("copy-1"))).thenReturn(List.of(row));

        try (var token = mockStatic(TokenUtil.class)) {
            token.when(TokenUtil::getUseridFromAuthToken).thenReturn("employee");
            var view = service.findMessagesByIds(List.of("copy-1")).get(0);

            assertEquals("doc-1", view.entityId());
            assertEquals("检测服务合同", view.extra().get("contractName"));
            assertEquals("采购付款", view.summary().reason());
            assertTrue(view.content().contains("金额：1200元；申请人：张三（2026年12月9日）"));
        }
    }

    @Test
    void generatesASingleSnapshotFromTheBusinessDocument() throws Exception {
        var candidates = mock(WorkflowCopyCandidateRepository.class);
        var configs = mock(WorkflowCopyConfigRepository.class);
        var deliveries = mock(WorkflowCopyDeliveryRepository.class);
        var generator = new WorkflowCopyServiceImpl(null, configs, cases, deliveries, candidates,
                null, null, messages, null);
        var doc = new PayVoucher();
        doc.setContractName("检测服务合同");
        doc.setPayDesc("合同首付款");
        doc.setPayAmount(new BigDecimal("1200"));
        doc.setCreateUsername("张三");
        doc.setCreateDate(LocalDateTime.of(2026, 12, 9, 10, 0));
        when(candidates.findDocument(WorkflowCopyType.PAY, "doc-1")).thenReturn(doc);

        generator.generate(WorkflowCopyType.PAY, new WorkflowCopyCandidate("proc-1", "doc-1", LocalDateTime.now()));

        var capture = org.mockito.ArgumentCaptor.forClass(WorkflowCopyCase.class);
        verify(candidates).insertCase(capture.capture());
        verify(candidates).findDocument(WorkflowCopyType.PAY, "doc-1");
        var snapshot = capture.getValue();
        assertEquals("doc-1", snapshot.getEntityId());
        assertEquals("合同首付款", snapshot.getReason());
        assertEquals(0, new BigDecimal("1200").compareTo(snapshot.getAmount()));
        assertEquals("张三", snapshot.getApplyName());
        assertEquals(doc.getCreateDate(), snapshot.getApplyTime());
        assertEquals("检测服务合同", JsonUtil.ObjectMapper().readTree(snapshot.getContent()).path("contractName").asText());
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
