package com.abt.oa.model;

import lombok.Getter;
import lombok.Setter;
import java.util.List;

/** 用车详情与还车预览，含完整加油明细。 */
@Getter
@Setter
public class FieldVehicleDetailVO extends FieldVehicleListVO {
    private boolean canEditBasic;
    private boolean canEditManaged;
    private List<FieldVehicleFuelVO> fuelItems = List.of();
    /** 管理更正成功时，同车相邻用车记录的里程差值提醒。 */
    private List<String> mileageWarnings = List.of();
}
