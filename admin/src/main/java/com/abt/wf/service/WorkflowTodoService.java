package com.abt.wf.service;

import com.abt.wf.model.WorkflowTodoQuery;
import com.abt.wf.model.WorkflowTodoVO;
import org.springframework.data.domain.Page;

/** 跨流程查询当前登录用户的待办。 */
public interface WorkflowTodoService {
    Page<WorkflowTodoVO> findPage(WorkflowTodoQuery query);
}
