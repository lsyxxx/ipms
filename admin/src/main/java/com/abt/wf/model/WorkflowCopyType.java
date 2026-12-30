package com.abt.wf.model;

import com.abt.sys.exception.BusinessException;
import com.abt.wf.entity.*;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;
import java.util.Optional;

import static com.abt.wf.config.WorkFlowConfig.*;

/** 支持办结抄送的财务流程及其业务主表。 */
@Getter
@RequiredArgsConstructor
public enum WorkflowCopyType {
    REIMBURSE(DEF_KEY_RBS, "费用报销", Reimburse.class),
    TRIP(DEF_KEY_TRIP, "差旅报销", TripMain.class),
    PAY(DEF_KEY_PAY_VOUCHER, "付款审批", PayVoucher.class),
    LOAN(DEF_KEY_LOAN, "借款申请", Loan.class),
    INVOICE(DEF_KEY_INV, "开票申请", InvoiceApply.class),
    OFFSET(DEF_KEY_INVOFFSET, "发票冲账", InvoiceOffset.class),
    PURCHASE(DEF_KEY_PURCHASE, "采购审批", PurchaseApplyMain.class);

    private final String key;
    private final String label;
    private final Class<? extends WorkflowBase> entityClass;

    public static WorkflowCopyType fromKey(String key) {
        return findByKey(key).orElseThrow(() -> new BusinessException("不支持该流程类型的抄送配置"));
    }

    public static Optional<WorkflowCopyType> findByKey(String key) {
        return Arrays.stream(values()).filter(type -> type.key.equals(key)).findFirst();
    }
}
