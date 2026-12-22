package com.abt.market.entity;

import com.abt.market.model.ImportSample;
import com.abt.sys.exception.BusinessException;
import com.fasterxml.jackson.annotation.JsonInclude;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

import org.apache.commons.lang3.StringUtils;
import org.hibernate.annotations.Nationalized;


/**
 * 结算导入临时明细。
 */
@Getter
@Setter
@Entity
@JsonInclude(JsonInclude.Include.NON_EMPTY)
@Table(name = "stlm_test_temp")
@NoArgsConstructor
public class StlmTestTemp {
    /** 临时明细主键，由 JPA 在插入时生成 UUID。 */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Size(max = 255)
    @Column(name = "id", nullable = false)
    private String id;

    /** 检测项目编码。 */
    @Size(max = 255)
    @Column(name = "check_module_id")
    private String checkModuleId;

    /** 检测项目名称。 */
    @Size(max = 100)
    @Column(name = "check_module_name", length = 100)
    private String checkModuleName;

    /** 委托项目编号。 */
    @Size(max = 50)
    @Column(name = "entrust_id", length = 50)
    private String entrustId;

    /**
     * 临时key
     */
    @Size(max = 255)
    @Column(name = "m_id")
    private String tempMid;

    /** 检测单价，单位为元。 */
    @Column(name = "price_", precision = 10, scale = 2)
    private BigDecimal price;

    /** 检测编号。 */
    @Size(max = 255)
    @NotNull
    @Column(name = "sample_no", nullable = false)
    private String sampleNo;

    /**
     * 导入时保存的样品名称快照，可以为空。
     */
    @Size(max = 50, message = "样品名称不能超过50个字符")
    @Nationalized
    @Column(name = "sample_name", length = 50)
    private String sampleName;

    /** 样品计量单位。 */
    @Size(max = 12)
    @Column(name = "sample_unit", length = 12)
    private String sampleUnit;

    /** 样品登记中的原检测编号。 */
    @Size(max = 255)
    @Column(name = "old_sample_no")
    private String oldSampleNo;

    /** 样品登记中的井号。 */
    @Size(max = 255)
    @Column(name = "well_no")
    private String wellNo;

    /**
     * 导入时的排序
     */
    @Column(name="sort_no")
    private Integer sortNo;

    public static StlmTestTemp from(ImportSample sample, String tempMid) {
        if (StringUtils.isBlank(tempMid)) {
            throw new IllegalArgumentException("tempMid不能为空");
        }
        StlmTestTemp stlmTestTemp = new StlmTestTemp();
        stlmTestTemp.setCheckModuleId(sample.getCheckModuleId());
        stlmTestTemp.setCheckModuleName(sample.getCheckModuleName());
        stlmTestTemp.setEntrustId(sample.getProjectNo());
        //是否可以转为BigDecimal
        if (StringUtils.isNotBlank(sample.getPrice())) {
            try {
                stlmTestTemp.setPrice(new BigDecimal(sample.getPrice()));
            } catch (NumberFormatException e) {
                throw new BusinessException(String.format("单价%s格式错误", sample.getPrice()));
            }
        }
        stlmTestTemp.setSampleNo(sample.getSampleNo());
        stlmTestTemp.setTempMid(tempMid);
        return  stlmTestTemp;
    }



}
