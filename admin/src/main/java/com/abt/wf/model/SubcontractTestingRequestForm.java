package com.abt.wf.model;

import com.abt.common.model.RequestForm;
import lombok.Getter;
import lombok.Setter;
import org.apache.commons.lang3.StringUtils;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 *
 */
@Getter
@Setter
public class SubcontractTestingRequestForm extends RequestForm {
    private String id;
    private String subcontractCompanyName;

    private List<String> ids;

    /**
     * 审批状态多选，优先于单个 {@link #getState()}。
     * 未传时仍按 state 过滤；state 可用逗号或分号分隔多个状态。
     */
    private List<String> states;

    /**
     * 有效状态：优先 states；否则按逗号/分号拆分 state。都为空表示不按状态过滤。
     */
    public List<String> effectiveStates() {
        if (states != null && !states.isEmpty()) {
            return states.stream()
                    .filter(StringUtils::isNotBlank)
                    .map(String::trim)
                    .collect(Collectors.toList());
        }
        if (StringUtils.isNotBlank(getState())) {
            return Arrays.stream(getState().split("[,;]"))
                    .map(String::trim)
                    .filter(StringUtils::isNotBlank)
                    .collect(Collectors.toList());
        }
        return Collections.emptyList();
    }
}
