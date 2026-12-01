package com.abt.wf.entity;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Nationalized;

/** 抄送配置版本的人员明细。 */
@Entity
@Table(name = "wf_copy_config_user")
@Getter
@Setter
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class WorkflowCopyConfigUser {
    /** 明细 ID。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 对应的抄送配置版本 ID。 */
    @Column(name = "m_id", nullable = false)
    private Long mainId;

    /** 配置的收件人用户 ID。 */
    @Nationalized
    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;
}
