package com.abt.finance.entity;

import com.abt.common.config.CommonJpaAuditListener;
import com.abt.common.config.ValidateGroup;
import com.abt.common.model.AuditInfo;
import com.abt.common.service.CommonJpaAudit;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.DynamicInsert;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.Nationalized;

/**
 * 费用分类
 */
@Getter
@Setter
@Entity
@DynamicUpdate
@DynamicInsert
@NoArgsConstructor
@Table(name = "fi_expense_category", indexes = {
        @Index(name = "idx_fi_exp_cat_code", columnList = "code_"),
        @Index(name = "idx_fi_exp_cat_enabled", columnList = "enabled_"),
        @Index(name = "idx_fi_exp_cat_sort", columnList = "sort_no")
})
@JsonInclude(JsonInclude.Include.NON_EMPTY)
@EntityListeners(CommonJpaAuditListener.class)
public class ExpenseCategory extends AuditInfo implements CommonJpaAudit {

    /** 费用分类主键 */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    /**
     * 分类编号，用户手动录入
     */
    @NotBlank(message = "分类编号不能为空", groups = {ValidateGroup.Save.class})
    @Size(max = 64, message = "分类编号不能超过64个字符", groups = {ValidateGroup.Save.class})
    @Column(name = "code_", length = 64, nullable = false)
    private String code;

    /**
     * 分类名称
     */
    @NotBlank(message = "分类名称不能为空", groups = {ValidateGroup.Save.class})
    @Size(max = 128, message = "分类名称不能超过128个字符", groups = {ValidateGroup.Save.class})
    @Column(name = "name_", length = 128, nullable = false)
    private String name;

    /** 审批路径编码，用于流程分支判断，多个分类可共用 */
    @Schema(description = "审批路径编码，用于流程分支判断", example = "ROUTE_X")
    @Size(max = 64, message = "审批路径编码不能超过64个字符", groups = ValidateGroup.Save.class)
    @Nationalized
    @Column(name = "approval_route_code", length = 64)
    private String approvalRouteCode;

    /** 审批路径名称，仅用于展示和说明，最多20个汉字 */
    @Schema(description = "审批路径名称，仅用于展示和说明，最多20个字符", example = "费用审批路径")
    @Size(max = 20, message = "审批路径名称不能超过20个字符", groups = ValidateGroup.Save.class)
    @Nationalized
    @Column(name = "approval_route_name", length = 20)
    private String approvalRouteName;

    /**
     * 排序号，按录入顺序递增，可手动调整
     */
    @Column(name = "sort_no", columnDefinition = "INT DEFAULT 0")
    private int sortNo;

    /**
     * 是否启用
     */
    @Column(name = "enabled_", columnDefinition = "BIT")
    private boolean enabled = true;

    /** 逻辑删除标记，false 为正常，true 为已删除 */
    @JsonIgnore
    @Column(name = "deleted_", nullable = false)
    private boolean deleted;

    /**
     * 备注
     */
    @Size(max = 256, message = "备注不能超过256个字符", groups = {ValidateGroup.Save.class})
    @Column(name = "remark_", length = 256)
    private String remark;
}
