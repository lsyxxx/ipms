package com.abt.wf.model;

/** 财务流程结束后供抄送后台复核的标识。 */
public record WorkflowCopyFinishedEvent(WorkflowCopyType type, String processInstanceId, String entityId) {
}
