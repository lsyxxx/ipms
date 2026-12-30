package com.abt.wf.entity;

import com.abt.wf.model.WorkflowCopyStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Nationalized;

import java.time.LocalDateTime;

/** 财务流程抄送的逐人发送任务。 */
@Entity
@Table(name = "wf_copy_delivery")
@Getter
@Setter
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class WorkflowCopyDelivery {
    /** 发送任务 ID。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 对应的抄送生成记录 ID。 */
    @Nationalized
    @Column(name = "m_id", nullable = false, length = 64)
    private String mainId;

    /** 收件人用户 ID。 */
    @Nationalized
    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    /** PENDING 待发，RETRY 等待重试，SENT 已发送，BLOCKED 需人工处理。 */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private WorkflowCopyStatus status;

    /** 已发生的发送失败次数。 */
    @Column(name = "failure_count", nullable = false)
    private int failureCount;

    /** 最近处理时间。 */
    @Column(name = "last_attempt_time")
    private LocalDateTime lastAttemptTime;

    /** 下一次处理时间。 */
    @Column(name = "next_attempt_time")
    private LocalDateTime nextAttemptTime;

    /** 最近失败原因或停发原因。 */
    @Nationalized
    @Column(name = "last_error", length = 500)
    private String lastError;

    /** 成功发送时间。 */
    @Column(name = "sent_time")
    private LocalDateTime sentTime;

    /** 已保存的站内信主键。 */
    @Nationalized
    @Column(name = "message_id", length = 64)
    private String messageId;
}
