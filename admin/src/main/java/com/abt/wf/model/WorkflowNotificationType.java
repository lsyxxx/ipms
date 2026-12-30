package com.abt.wf.model;

import static com.abt.wf.config.WorkFlowConfig.*;

/** OA 可打开的流程类型、名称以及小程序详情参数。 */
public record WorkflowNotificationType(String name, String miniProgramType) {
    public static WorkflowNotificationType fromKey(String key) {
        if (key == null) return null;
        return switch (key) {
            case DEF_KEY_RBS -> new WorkflowNotificationType("日常报销", "rbs");
            case DEF_KEY_TRIP -> new WorkflowNotificationType("差旅报销", "trip");
            case DEF_KEY_INV -> new WorkflowNotificationType("开票申请", "inv");
            case DEF_KEY_PAY_VOUCHER -> new WorkflowNotificationType("款项支付", "pay");
            case DEF_KEY_LOAN -> new WorkflowNotificationType("借款单", "loan");
            case DEF_KEY_INVOFFSET -> new WorkflowNotificationType("发票冲账", "invoffset");
            case DEF_KEY_PURCHASE -> new WorkflowNotificationType("采购申请", "purchase");
            case DEF_KEY_SBCT -> new WorkflowNotificationType("外送检测", "sbct");
            case DEF_KEY_SBCT_STL -> new WorkflowNotificationType("外送结算", "sbctstl");
            default -> null;
        };
    }
}
