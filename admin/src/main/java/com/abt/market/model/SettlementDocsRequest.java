package com.abt.market.model;

import com.abt.sys.model.entity.SystemFile;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * 结算单据附件更新参数。
 */
@Getter
@Setter
public class SettlementDocsRequest {
    @NotBlank(message = "结算单号不能为空")
    private String id;

    @NotNull(message = "请提交结算单据列表，清空附件时传空列表")
    private List<@NotNull(message = "结算单据列表不能包含空附件") SystemFile> settlementDocs;
}
