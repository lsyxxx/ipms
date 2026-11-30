package com.abt.oa.model;

import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 正式用车记录的管理更正表单，记录 ID 仅用于定位。 */
@Getter
@Setter
public class FieldVehicleManagedUpdateRequest extends FieldVehicleUpdateRequest {
    @NotNull(message = "用车日期不能为空")
    private LocalDate useDate;
    private LocalDate expectedReturnDate;
    @NotNull(message = "起始公里数不能为空")
    @DecimalMin(value = "0.00", message = "起始公里数不能小于0")
    @Digits(integer = 16, fraction = 2, message = "起始公里数最多16位整数和2位小数")
    private BigDecimal startMileage;
    @Size(max = 1000, message = "备注不能超过1000个字符")
    private String remark;
    private LocalDate endDate;
    @DecimalMin(value = "0.00", message = "结束公里数不能小于0")
    @Digits(integer = 16, fraction = 2, message = "结束公里数最多16位整数和2位小数")
    private BigDecimal endMileage;
}
