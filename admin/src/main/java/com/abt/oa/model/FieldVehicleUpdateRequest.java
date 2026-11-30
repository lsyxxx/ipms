package com.abt.oa.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** 基础编辑表单，提供记录标识和五项用车资料。 */
@Getter
@Setter
public class FieldVehicleUpdateRequest extends FieldVehicleUsageRequest {
    @NotBlank(message = "用车记录标识不能为空")
    @Size(max = 50, message = "记录标识不能超过50个字符")
    private String id;
}
