package com.abt.wf.service.impl;

import com.abt.finance.entity.ExpenseCategory;
import com.abt.finance.service.ExpenseCategorySupport;
import com.abt.sys.exception.BusinessException;
import com.abt.wf.entity.Reimburse;
import com.abt.wf.util.WorkFlowUtil;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.task.Task;
import org.camunda.bpm.model.bpmn.Bpmn;
import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.camunda.bpm.model.bpmn.instance.FlowNode;
import org.camunda.bpm.model.bpmn.instance.UserTask;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 验证报销流程分支及财务总监确认费用分类的行为。 */
@ExtendWith(MockitoExtension.class)
class ReimburseApprovalRouteTest {
    @Mock
    private RepositoryService repositoryService;
    @Mock
    private RuntimeService runtimeService;
    @Mock
    private ExpenseCategorySupport expenseCategorySupport;
    @InjectMocks
    private ReimburseServiceImpl service;

    @ParameterizedTest
    @CsvSource({
            "DAILY, 3000, ABT, EDGM acct",
            "DAILY, 3000.01, ABT, EDGM ceo chief acct",
            "FIXED, 3000, QT, acct_QT 归档",
            "BULK, 3000, ABT, ceo chief acct",
            "MARKET, 3000, ABT, chief acct",
            "PRJ_STLM, 3000, ABT, ceo chief acct"
    })
    void followsExpenseRoute(String route, double cost, String company, String expectedTasks) throws IOException {
        BpmnModelInstance model = readModel("rbsMulti.bpmn");
        Bpmn.validateModel(model);
        FlowNode finance = model.getModelElementById(ReimburseServiceImpl.RBS_TASK_FINMGR);
        List<FlowNode> nodes = new ArrayList<>();
        WorkFlowUtil.findActivityNodes(finance, nodes,
                Map.of("expenseApprovalRoute", route, "cost", cost, "company", company));
        List<String> tasks = nodes.stream().skip(1).filter(UserTask.class::isInstance)
                .map(node -> node.getId().startsWith("rbsMulti_")
                        ? node.getId().substring("rbsMulti_".length()) : node.getName())
                .toList();
        assertEquals(List.of(expectedTasks.split(" ")), tasks);
    }

    @Test
    void confirmsCategoryBeforeCompletingNewFinanceTask() throws IOException {
        Task task = financeTask(readModel("rbsMulti.bpmn"));
        Reimburse form = new Reimburse();
        Reimburse entity = new Reimburse();
        assertThrows(BusinessException.class, () -> service.beforePass(form, entity, task));
        verifyNoInteractions(expenseCategorySupport, runtimeService);

        form.setExpenseCategoryId("category-id");
        ExpenseCategory category = new ExpenseCategory();
        when(expenseCategorySupport.fillForApproval(entity, "category-id")).thenReturn(category);
        assertThrows(BusinessException.class, () -> service.beforePass(form, entity, task));
        verifyNoInteractions(runtimeService);

        category.setApprovalRouteCode("DAILY");
        when(task.getProcessInstanceId()).thenReturn("process-id");
        service.beforePass(form, entity, task);
        verify(runtimeService).setVariable("process-id", "expenseApprovalRoute", "DAILY");
    }

    @Test
    void preservesLegacyFinanceApproval() {
        BpmnModelInstance legacyModel = Bpmn.createExecutableProcess("rbsMulti")
                .startEvent().userTask(ReimburseServiceImpl.RBS_TASK_FINMGR).endEvent().done();
        service.beforePass(new Reimburse(), new Reimburse(), financeTask(legacyModel));
        verifyNoInteractions(expenseCategorySupport, runtimeService);
    }

    private Task financeTask(BpmnModelInstance model) {
        Task task = mock(Task.class);
        when(task.getTaskDefinitionKey()).thenReturn(ReimburseServiceImpl.RBS_TASK_FINMGR);
        when(task.getProcessDefinitionId()).thenReturn("definition-id");
        when(repositoryService.getBpmnModelInstance("definition-id")).thenReturn(model);
        return task;
    }

    private BpmnModelInstance readModel(String filename) throws IOException {
        try (var bpmn = getClass().getResourceAsStream("/process/" + filename)) {
            return Bpmn.readModelFromStream(bpmn);
        }
    }
}
