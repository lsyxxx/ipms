package com.abt.wf.entity;

import com.abt.wf.model.WorkflowCopyStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Nationalized;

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
