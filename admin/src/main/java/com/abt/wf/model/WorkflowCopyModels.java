package com.abt.wf.model;

import com.abt.common.model.RequestForm;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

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
                               String lastError, LocalDateTime sentTime, String messageId, String recipientName,
                               String documentNo, String processKey, String processName, String content) {
    }

    /** 投递列表的查询条件，发送日期包含所选起止日。 */
    @Getter
    @Setter
    public static class DeliveryQuery extends RequestForm {
        @Size(max = 64, message = "流程实例 ID 最长 64 个字符")
        private String processInstanceId;
        @Size(max = 64, message = "接收人 ID 最长 64 个字符")
        private String recipientId;
        @Size(max = 64, message = "单据编号最长 64 个字符")
        private String documentNo;
        @Size(max = 64, message = "流程类型最长 64 个字符")
        private String processKey;
        @Size(max = 200, message = "抄送信息关键字最长 200 个字符")
        private String content;
        private WorkflowCopyStatus status;
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        private LocalDate sentFrom;
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        private LocalDate sentTo;
    }

    public record MessageView(String id, String processKey, String entityId, String title, String content,
                              Integer readStatus, LocalDateTime createTime, String href,
                              @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime readTime,
                              WorkflowSummary summary, Map<String, Object> extra) {
    }

    public record UnreadCountView(long unreadCount, List<ProcessUnreadCount> processCounts) {
    }

    public record ProcessUnreadCount(String processKey, long unreadCount) {
    }
}
