package com.abt.wf.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDateTime;
import java.util.List;

/** 财务抄送管理和收件箱的接口模型。 */
public final class WorkflowCopyModels {
    private WorkflowCopyModels() {
    }

    public record ConfigRequest(
            @NotBlank(message = "请选择流程类型") String processKey,
            @NotNull(message = "请提供抄送人列表")
            @Size(max = 100, message = "抄送人最多100人")
            List<@NotBlank(message = "用户ID不能为空") @Size(max = 64, message = "用户ID最长64个字符") String> userIds) {
    }

    public record ConfigView(String processKey, String processName, Long versionId,
                             LocalDateTime effectiveTime, List<String> userIds) {
    }

    public record CaseView(String processInstanceId, String processKey, String entityId, LocalDateTime endTime,
                           Long configId, WorkflowCopyStatus status, int failureCount, String lastError,
                           LocalDateTime nextAttemptTime) {
    }

    public record DeliveryView(Long id, String processInstanceId, String userId, WorkflowCopyStatus status,
                               int failureCount, LocalDateTime lastAttemptTime, LocalDateTime nextAttemptTime,
                               String lastError, LocalDateTime sentTime, String messageId) {
    }

    public record MessageView(String id, String processKey, String entityId, String title, String content,
                              Integer readStatus, LocalDateTime createTime, String href,
                              @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime readTime,
                              WorkflowSummary summary) {
    }

    public record UnreadCountView(long unreadCount, List<ProcessUnreadCount> processCounts) {
    }

    public record ProcessUnreadCount(String processKey, long unreadCount) {
    }
}
