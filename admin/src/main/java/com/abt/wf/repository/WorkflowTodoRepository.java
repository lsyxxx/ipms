package com.abt.wf.repository;

import com.abt.wf.entity.InvoiceApply;
import com.abt.wf.entity.InvoiceOffset;
import com.abt.wf.entity.Loan;
import com.abt.wf.entity.PayVoucher;
import com.abt.wf.entity.PurchaseApplyMain;
import com.abt.wf.entity.Reimburse;
import com.abt.wf.entity.SubcontractTesting;
import com.abt.wf.entity.SubcontractTestingSettlementMain;
import com.abt.wf.entity.TripMain;
import com.abt.wf.entity.WorkflowBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;
import lombok.RequiredArgsConstructor;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.repository.ProcessDefinition;
import org.camunda.bpm.engine.task.Task;
import org.camunda.bpm.engine.task.TaskQuery;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import static com.abt.wf.config.WorkFlowConfig.*;

/** 查询运行中的流程任务及当前页所需的业务单据摘要。 */
@Repository
@RequiredArgsConstructor
public class WorkflowTodoRepository {
    private static final Map<String, BusinessSource> BUSINESS_SOURCES = Map.of(
            DEF_KEY_RBS, new BusinessSource(Reimburse.class, "cost", "reason", true),
            DEF_KEY_TRIP, new BusinessSource(TripMain.class, "sum", "reason", true),
            DEF_KEY_PAY_VOUCHER, new BusinessSource(PayVoucher.class, "payAmount", "payDesc", true),
            DEF_KEY_LOAN, new BusinessSource(Loan.class, "loanAmount", "reason", true),
            DEF_KEY_INV, new BusinessSource(InvoiceApply.class, "invoiceAmount", "remark", false),
            DEF_KEY_INVOFFSET, new BusinessSource(InvoiceOffset.class, "invoiceAmount", "title", true),
            DEF_KEY_PURCHASE, new BusinessSource(PurchaseApplyMain.class, "cost", null, false),
            DEF_KEY_SBCT, new BusinessSource(SubcontractTesting.class, "cost", "reason", true),
            DEF_KEY_SBCT_STL, new BusinessSource(SubcontractTestingSettlementMain.class, "costWithTax", "remark", false));

    private final TaskService taskService;
    private final RepositoryService repositoryService;
    private final EntityManager entityManager;

    public Page<Task> findPage(String userId, String processDefinitionKey, String taskName, Pageable pageable) {
        if (processDefinitionKey != null && !BUSINESS_SOURCES.containsKey(processDefinitionKey)) {
            return Page.empty(pageable);
        }

        TaskQuery query = taskService.createTaskQuery().active()
                .processDefinitionKeyIn(processDefinitionKey == null
                        ? BUSINESS_SOURCES.keySet().toArray(String[]::new) : new String[]{processDefinitionKey})
                .or().taskAssignee(userId).taskCandidateUser(userId).endOr();
        if (taskName != null) {
            query.taskName(taskName);
        }

        long total = query.count();
        List<Task> tasks = pageable.getOffset() >= total ? List.of() : query
                .orderByTaskCreateTime().desc().orderByTaskId().desc()
                .listPage(Math.toIntExact(pageable.getOffset()), pageable.getPageSize());
        return new PageImpl<>(tasks, pageable, total);
    }

    public List<ProcessDefinition> findDefinitions(Collection<String> definitionIds) {
        return repositoryService.createProcessDefinitionQuery()
                .processDefinitionIdIn(definitionIds.toArray(String[]::new)).list();
    }

    public List<BusinessSummary> findBusinessSummaries(String processDefinitionKey, Collection<String> instanceIds) {
        BusinessSource source = BUSINESS_SOURCES.get(processDefinitionKey);
        CriteriaBuilder builder = entityManager.getCriteriaBuilder();
        CriteriaQuery<BusinessSummary> query = builder.createQuery(BusinessSummary.class);
        Root<? extends WorkflowBase> business = query.from(source.entity());
        query.select(builder.construct(BusinessSummary.class,
                        business.get("processInstanceId"), business.get("id"), business.get("serviceName"),
                        business.get("createUserid"), business.get("createUsername"), business.get("createDeptName"),
                        business.get(source.amountField())))
                .where(business.get("processInstanceId").in(instanceIds));
        return entityManager.createQuery(query).getResultList();
    }

    /** 按单据主键读取通知所需字段，兼容没有流程摘要的存量单据。 */
    public NotificationDetails findNotificationDetails(String processKey, String businessId) {
        BusinessSource source = processKey == null ? null : BUSINESS_SOURCES.get(processKey);
        if (source == null || businessId == null) return null;
        CriteriaBuilder builder = entityManager.getCriteriaBuilder();
        CriteriaQuery<NotificationDetails> query = builder.createQuery(NotificationDetails.class);
        Root<? extends WorkflowBase> business = query.from(source.entity());
        query.select(builder.construct(NotificationDetails.class, business.get("createUsername"),
                        source.subjectField() == null ? builder.nullLiteral(String.class) : business.get(source.subjectField())))
                .where(builder.equal(business.get("id"), businessId));
        return entityManager.createQuery(query).getResultList().stream().findFirst().orElse(null);
    }

    /** 部分流程的站内摘要使用合同名、公司名或清单条数，不能当作审批事由。 */
    public boolean hasSubjectInSummary(String processKey) {
        BusinessSource source = processKey == null ? null : BUSINESS_SOURCES.get(processKey);
        return source != null && source.summaryHasSubject();
    }

    /** 流程类型与现有业务实体的映射。 */
    private record BusinessSource(Class<? extends WorkflowBase> entity, String amountField, String subjectField,
                                  boolean summaryHasSubject) {
    }

    /** 通知所需的申请人和单据事由。 */
    public record NotificationDetails(String applicantName, String subject) {
    }

    /** 批量查询业务主表时使用的字段投影。 */
    public record BusinessSummary(String processInstanceId, String businessId, String title, String applicantId,
                                  String applicantName, String departmentName, Number amount) {
    }
}
