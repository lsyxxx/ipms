package com.abt.wf.model;

import java.time.LocalDateTime;

/** 通过正常办结校验的流程及其办结时间。 */
public record WorkflowCopyCandidate(String processInstanceId, String entityId, LocalDateTime endTime) {
}
