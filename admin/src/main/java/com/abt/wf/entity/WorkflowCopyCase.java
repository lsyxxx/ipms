package com.abt.wf.entity;

import com.abt.wf.model.WorkflowCopyStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Nationalized;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 财务办结实例的抄送生成记录。 */
@Entity
@Table(name = "wf_copy_case")
@Getter
@Setter
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class WorkflowCopyCase {
    /** Camunda 流程实例 ID。 */
    @Id
    @Nationalized
    @Column(name = "process_instance_id", length = 64)
    private String processInstanceId;

    /** Camunda 流程定义键。 */
    @Column(name = "process_key", nullable = false, length = 64)
    private String processKey;

    /** 财务单据主键。 */
    @Nationalized
    @Column(name = "entity_id", nullable = false, length = 64)
    private String entityId;

    /** 办结时的流程事由。 */
    @Nationalized
    @Column(name = "reason", length = 240)
    private String reason;

    /** 办结时的流程金额。 */
    @Column(name = "amount", precision = 19, scale = 4)
    private BigDecimal amount;

    /** 办结时保留的申请人姓名。 */
    @Nationalized
    @Column(name = "apply_name", length = 100)
    private String applyName;

    /** 业务单据的申请时间。 */
    @Column(name = "apply_time")
    private LocalDateTime applyTime;

    /** 额外业务字段的 JSON 对象，空对象表示没有额外字段，NULL 表示旧记录未保存快照。 */
    @Nationalized
    @Column(name = "content", columnDefinition = "NVARCHAR(MAX)")
    private String content;

    /** Camunda 正常办结时间。 */
    @Column(name = "end_time", nullable = false)
    private LocalDateTime endTime;

    /** 使用的抄送配置版本 ID。 */
    @Column(name = "config_id")
    private Long configId;

    /** READY 已建任务，SKIPPED 无需抄送，RETRY 等待重新生成。 */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private WorkflowCopyStatus status;

    /** 已发生的生成失败次数。 */
    @Column(name = "failure_count", nullable = false)
    private int failureCount;

    /** 最近失败原因。 */
    @Nationalized
    @Column(name = "last_error", length = 500)
    private String lastError;

    /** 下一次生成时间。 */
    @Column(name = "next_attempt_time")
    private LocalDateTime nextAttemptTime;
}
