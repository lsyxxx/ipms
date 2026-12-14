package com.abt.wf.model;

import com.abt.common.model.RequestForm;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** 统一待办分页条件，页码从 1 开始。 */
@Getter
@Setter
public class WorkflowTodoQuery extends RequestForm {
    @Size(max = 64, message = "流程定义 Key 不能超过 64 个字符")
    private String processDefinitionKey;

    public WorkflowTodoQuery() {
        setLimit(DEFAULT_LIMIT);
    }

    @Override
    @Min(value = 1, message = "页码最小为 1")
    public int getPage() {
        return super.getPage();
    }

    @Override
    @Min(value = 1, message = "每页数量最小为 1")
    @Max(value = 100, message = "每页数量不能超过 100")
    public int getLimit() {
        return super.getLimit();
    }

    @Override
    @Size(max = 255, message = "任务名称不能超过 255 个字符")
    public String getTaskName() {
        return super.getTaskName();
    }
}
