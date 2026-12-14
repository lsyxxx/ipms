package com.abt.wf.model;

import com.abt.wf.entity.*;
import org.apache.commons.lang3.StringUtils;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

/** 写入流程实例并在抄送投递时保留的单据摘要。 */
public record WorkflowSummary(String processInstanceId, String businessTitle, String reason,
                              String applicantName, String departmentName, BigDecimal amount,
                              String businessCreateTime) {
    public static final String VARIABLE = "workflowSummary";
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static WorkflowSummary from(WorkflowBase entity) {
        if (entity instanceof Reimburse row) return from(row, row.getReason(), row.getCost());
        if (entity instanceof TripMain row) return from(row, row.getReason(), row.getSum());
        if (entity instanceof InvoiceApply row) return from(row, row.getContractName(), row.getInvoiceAmount());
        if (entity instanceof PayVoucher row) return from(row, row.getPayDesc(), row.getPayAmount());
        if (entity instanceof Loan row) return from(row, row.getReason(), row.getLoanAmount());
        if (entity instanceof InvoiceOffset row) return from(row, row.getTitle(), row.getInvoiceAmount());
        if (entity instanceof PurchaseApplyMain row) return from(row, purchaseReason(row), row.getCost());
        if (entity instanceof SubcontractTesting row) return from(row, row.getReason(), row.getCost());
        if (entity instanceof SubcontractTestingSettlementMain row) {
            return from(row, row.getSubcontractCompany(), row.getCostWithTax());
        }
        return null;
    }

    private static WorkflowSummary from(WorkflowBase entity, String reason, Number amount) {
        return new WorkflowSummary(entity.getProcessInstanceId(), StringUtils.left(entity.getServiceName(), 100),
                StringUtils.left(reason, 240), StringUtils.left(entity.getCreateUsername(), 100),
                StringUtils.left(entity.getCreateDeptName(), 100),
                amount == null ? null : new BigDecimal(amount.toString()),
                entity.getCreateDate() == null ? null : TIME_FORMAT.format(entity.getCreateDate()));
    }

    private static String purchaseReason(PurchaseApplyMain entity) {
        return entity.getDetails() == null || entity.getDetails().isEmpty()
                ? "采购申请" : "采购清单 " + entity.getDetails().size() + " 项";
    }
}
