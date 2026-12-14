package com.abt.wf.controller;

import com.abt.common.model.R;
import com.abt.wf.model.WorkflowTodoQuery;
import com.abt.wf.model.WorkflowTodoVO;
import com.abt.wf.service.WorkflowTodoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 当前登录用户的统一流程待办接口。 */
@RestController
@RequestMapping("/wf/todo")
@RequiredArgsConstructor
public class WorkflowTodoController {
    private final WorkflowTodoService workflowTodoService;

    @InitBinder
    public void initBinder(WebDataBinder binder) {
        binder.setAllowedFields("page", "limit", "processDefinitionKey", "taskName");
    }

    @GetMapping("/find-page")
    public R<Page<WorkflowTodoVO>> findPage(@Valid @ModelAttribute WorkflowTodoQuery query) {
        return R.success(workflowTodoService.findPage(query));
    }
}
