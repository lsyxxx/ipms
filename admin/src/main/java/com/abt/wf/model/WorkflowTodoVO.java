package com.abt.wf.model;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDateTime;

/** 统一待办列表中的任务和业务摘要。 */
public record WorkflowTodoVO(
        String taskId,
        String processInstanceId,
        String processDefinitionKey,
        String processName,
        String taskDefinitionKey,
        String taskName,
        String assigneeId,
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime taskCreateTime,
        String businessId,
        String businessTitle,
        String applicantId,
        String applicantName,
        String departmentName,
        Number amount) {
}
