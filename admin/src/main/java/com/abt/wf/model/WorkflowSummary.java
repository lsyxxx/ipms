package com.abt.wf.model;

import com.abt.finance.model.WithExpenseCategory;
import com.abt.wf.entity.*;
import org.apache.commons.lang3.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** 写入流程实例并在抄送投递时保留的单据摘要。 */
public record WorkflowSummary(String processInstanceId, String businessTitle, String reason,
                              String applicantName, String departmentName, BigDecimal amount,
                              String businessCreateTime) {
    public static final String VARIABLE = "workflowSummary";
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final DateTimeFormatter COPY_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy年M月d日");

    /** 统一生成审批通过后的抄送正文。 */
    public String approvedCopyContent(String processName) {
        String applicant = StringUtils.defaultIfBlank(applicantName, "未填写");
        if (StringUtils.isNotBlank(businessCreateTime)) {
            try {
                applicant += "（" + LocalDateTime.parse(businessCreateTime, TIME_FORMAT).format(COPY_DATE_FORMAT) + "）";
            } catch (DateTimeParseException ignored) {
                // 旧摘要缺少标准日期时仍展示申请人。
            }
        }
        String money = amount == null ? "未填写" : amount.stripTrailingZeros().toPlainString() + "元";
        return StringUtils.defaultIfBlank(processName, StringUtils.defaultIfBlank(businessTitle, "流程"))
                + "已审批通过。事由：" + StringUtils.defaultIfBlank(reason, "未填写")
                + "；金额：" + money + "；申请人：" + applicant + "。";
    }

    public static WorkflowSummary fromCase(WorkflowCopyCase row, String title, String department) {
        return new WorkflowSummary(row.getProcessInstanceId(), title, row.getReason(), row.getApplyName(), department,
                row.getAmount(), row.getApplyTime() == null ? null : TIME_FORMAT.format(row.getApplyTime()));
    }

    /** 各流程选择用于展示的字段，保留业务字段名。 */
    public static Map<String, Object> copyFields(WorkflowBase entity) {
        Map<String, Object> fields = new LinkedHashMap<>();
        putField(fields, "departmentName", entity.getCreateDeptName());
        if (entity instanceof WithExpenseCategory row) {
            putField(fields, "expenseCategoryName", row.getExpenseCategoryName());
        }

        if (entity instanceof Reimburse row) {
            putField(fields, "project", row.getProject());
            putField(fields, "company", row.getCompany());
        } else if (entity instanceof TripMain row) {
            putField(fields, "project", row.getProject());
            putField(fields, "company", row.getCompany());
        } else if (entity instanceof PayVoucher row) {
            putField(fields, "contractName", row.getContractName());
            putField(fields, "receiveUser", row.getReceiveUser());
        } else if (entity instanceof Loan row) {
            putField(fields, "project", row.getProject());
            putField(fields, "receiveUser", row.getReceiveUser());
        } else if (entity instanceof InvoiceApply row) {
            putField(fields, "contractName", row.getContractName());
            putField(fields, "clientName", row.getClientName());
            putField(fields, "invoiceType", row.getInvoiceType());
        } else if (entity instanceof InvoiceOffset row) {
            putField(fields, "contractName", row.getContractName());
            putField(fields, "supplierName", row.getSupplierName());
            putField(fields, "invoiceCode", row.getInvoiceCode());
        } else if (entity instanceof PurchaseApplyMain row && row.getDetails() != null) {
            fields.put("itemCount", row.getDetails().size());
        }
        return fields;
    }

    private static void putField(Map<String, Object> fields, String key, String value) {
        if (StringUtils.isNotBlank(value)) fields.put(key, value);
    }

    public static WorkflowSummary from(WorkflowBase entity) {
        if (entity instanceof Reimburse row) return from(row, row.getReason(), row.getCost());
        if (entity instanceof TripMain row) return from(row, row.getReason(), row.getSum());
        if (entity instanceof InvoiceApply row) return from(row, StringUtils.defaultIfBlank(row.getRemark(), row.getContractName()), row.getInvoiceAmount());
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
        if (entity.getDetails() == null || entity.getDetails().isEmpty()) return "采购申请";
        String uses = entity.getDetails().stream().map(PurchaseApplyDetail::getUsage)
                .map(StringUtils::trimToNull).filter(Objects::nonNull).distinct()
                .collect(Collectors.joining("、"));
        return StringUtils.defaultIfBlank(uses, "采购清单 " + entity.getDetails().size() + " 项");
    }
}
