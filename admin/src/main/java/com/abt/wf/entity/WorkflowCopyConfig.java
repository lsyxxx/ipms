package com.abt.wf.entity;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Nationalized;

import java.time.LocalDateTime;

/** 财务流程抄送配置的不可变版本。 */
@Entity
@Table(name = "wf_copy_config")
@Getter
@Setter
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class WorkflowCopyConfig {
    /** 配置版本 ID。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Camunda 流程定义键。 */
    @Column(name = "process_key", nullable = false, length = 64)
    private String processKey;

    /** 配置生效时间。 */
    @Column(name = "effective_time", nullable = false)
    private LocalDateTime effectiveTime;

    /** 保存配置的用户 ID。 */
    @Nationalized
    @Column(name = "create_user_id", nullable = false, length = 64)
    private String createUserId;

    /** 抄送收件人 ID 的 JSON 数组，空数组表示关闭抄送。 */
    @Nationalized
    @Column(name = "recipient_ids", nullable = false, columnDefinition = "NVARCHAR(MAX)")
    private String recipientIds;
}
