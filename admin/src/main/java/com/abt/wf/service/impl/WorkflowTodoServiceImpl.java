package com.abt.wf.service.impl;

import com.abt.common.util.TimeUtil;
import com.abt.common.util.TokenUtil;
import com.abt.sys.exception.BusinessException;
import com.abt.wf.model.WorkflowTodoQuery;
import com.abt.wf.model.WorkflowTodoVO;
import com.abt.wf.repository.WorkflowTodoRepository;
import com.abt.wf.repository.WorkflowTodoRepository.BusinessSummary;
import com.abt.wf.service.WorkflowTodoService;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.camunda.bpm.engine.repository.ProcessDefinition;
import org.camunda.bpm.engine.task.Task;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 统一查询待办并组装当前页的业务摘要。 */
@Service
@RequiredArgsConstructor
public class WorkflowTodoServiceImpl implements WorkflowTodoService {
    private final WorkflowTodoRepository repository;

    @Override
    public Page<WorkflowTodoVO> findPage(WorkflowTodoQuery query) {
        String userId = TokenUtil.getUseridFromAuthToken();
        if (StringUtils.isBlank(userId)) {
            throw new BusinessException("无法识别当前登录用户");
        }

        PageRequest pageable = PageRequest.of(query.jpaPage(), query.getLimit());
        if (pageable.getOffset() > Integer.MAX_VALUE - pageable.getPageSize()) {
            throw new BusinessException("待办查询页码过大");
        }

        Page<Task> tasks = repository.findPage(userId, StringUtils.trimToNull(query.getProcessDefinitionKey()),
                StringUtils.trimToNull(query.getTaskName()), pageable);
        if (tasks.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, tasks.getTotalElements());
        }

        Set<String> definitionIds = tasks.stream().map(Task::getProcessDefinitionId).collect(Collectors.toSet());
        Map<String, ProcessDefinition> definitions = repository.findDefinitions(definitionIds).stream()
                .collect(Collectors.toMap(ProcessDefinition::getId, Function.identity()));
        Map<String, BusinessSummary> summaries = findBusinessSummaries(tasks.getContent(), definitions);
        return tasks.map(task -> toView(task, definitions.get(task.getProcessDefinitionId()),
                summaries.get(task.getProcessInstanceId())));
    }

    /** 按流程类型批量加载当前页涉及的业务单据。 */
    private Map<String, BusinessSummary> findBusinessSummaries(List<Task> tasks,
                                                              Map<String, ProcessDefinition> definitions) {
        Map<String, Set<String>> instancesByKey = new HashMap<>();
        for (Task task : tasks) {
            ProcessDefinition definition = definitions.get(task.getProcessDefinitionId());
            if (definition != null) {
                instancesByKey.computeIfAbsent(definition.getKey(), key -> new HashSet<>())
                        .add(task.getProcessInstanceId());
            }
        }

        Map<String, BusinessSummary> summaries = new HashMap<>();
        instancesByKey.forEach((key, ids) -> repository.findBusinessSummaries(key, ids)
                .forEach(summary -> summaries.put(summary.processInstanceId(), summary)));
        return summaries;
    }

    private WorkflowTodoVO toView(Task task, ProcessDefinition definition, BusinessSummary summary) {
        String key = definition == null ? null : definition.getKey();
        String processName = definition == null ? null : StringUtils.defaultIfBlank(definition.getName(), key);
        return new WorkflowTodoVO(task.getId(), task.getProcessInstanceId(), key, processName,
                task.getTaskDefinitionKey(), task.getName(), task.getAssignee(), TimeUtil.from(task.getCreateTime()),
                summary == null ? null : summary.businessId(),
                summary == null ? processName : StringUtils.defaultIfBlank(summary.title(), processName),
                summary == null ? null : summary.applicantId(), summary == null ? null : summary.applicantName(),
                summary == null ? null : summary.departmentName(), summary == null ? null : summary.amount());
    }
}
