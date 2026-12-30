package com.abt.wf.service.impl;

import com.abt.common.model.RequestForm;
import com.abt.common.util.JsonUtil;
import com.abt.common.util.TimeUtil;
import com.abt.finance.entity.CreditBook;
import com.abt.finance.entity.ExpenseCategory;
import com.abt.finance.service.CreditBookService;
import com.abt.finance.service.ExpenseCategorySupport;
import com.abt.finance.service.InvoiceService;
import com.abt.sys.exception.BusinessException;
import com.abt.sys.model.entity.SystemFile;
import com.abt.sys.service.IFileService;
import com.abt.sys.service.UserService;
import com.abt.wf.config.Constants;
import com.abt.wf.entity.FlowOperationLog;
import com.abt.wf.entity.PayVoucher;
import com.abt.wf.model.PayVoucherRequestForm;
import com.abt.wf.model.ReimburseExportDTO;
import com.abt.wf.model.UserTaskDTO;
import com.abt.common.model.ValidationResult;
import com.abt.wf.repository.PayVoucherRepository;
import com.abt.wf.service.FlowOperationLogService;
import com.abt.wf.service.PayVoucherService;
import com.abt.wf.service.SignatureService;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.camunda.bpm.engine.*;
import org.camunda.bpm.engine.task.Task;
import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.abt.wf.config.Constants.*;
import static com.abt.wf.config.WorkFlowConfig.DEF_KEY_PAY_VOUCHER;

/**
 * 款项支付申请与费用分类审批。
 */
@Service(DEF_KEY_PAY_VOUCHER)
@Slf4j
public class PayVoucherServiceImpl extends AbstractWorkflowCommonServiceImpl<PayVoucher, PayVoucherRequestForm> implements PayVoucherService{

    private static final String EXPENSE_APPROVAL_ROUTE = "expenseApprovalRoute";
    private static final String EXPENSE_APPROVAL_GATEWAY = "Gateway_1lg9a20";
    private static final Set<String> EXPENSE_APPROVAL_ROUTES = Set.of("DAILY", "FIXED", "BULK", "MARKET", "PRJ_STLM");

    private final IdentityService identityService;
    private final UserService userService;
    private final TaskService taskService;
    private final FlowOperationLogService flowOperationLogService;
    private final RepositoryService repositoryService;
    private final RuntimeService runtimeService;
    private final PayVoucherRepository payVoucherRepository;
    private final SignatureService signatureService;
    private final BpmnModelInstance payVoucherModelInstance;
    private final CreditAndDebitBook<PayVoucher> creditAndDebitBook;

    private final IFileService fileService;
    private final HistoryService historyService;
    private final CreditBookService creditBookService;
    private final InvoiceService invoiceService;
    private final ExpenseCategorySupport expenseCategorySupport;

    public PayVoucherServiceImpl(IdentityService identityService, FlowOperationLogService flowOperationLogService, TaskService taskService,
                                 @Qualifier("sqlServerUserService") UserService userService, RepositoryService repositoryService, RuntimeService runtimeService, PayVoucherRepository payVoucherRepository, SignatureService signatureService,
                                 @Qualifier("payVoucherBpmnModelInstance") BpmnModelInstance payVoucherModelInstance, CreditAndDebitBook<PayVoucher> creditAndDebitBook, IFileService fileService, HistoryService historyService, CreditBookService creditBookService, InvoiceService invoiceService, ExpenseCategorySupport expenseCategorySupport) {
        super(identityService, flowOperationLogService, taskService, userService, repositoryService, runtimeService, fileService, historyService, signatureService);
        this.identityService = identityService;
        this.flowOperationLogService = flowOperationLogService;
        this.userService = userService;
        this.taskService = taskService;
        this.repositoryService = repositoryService;
        this.runtimeService = runtimeService;
        this.payVoucherRepository = payVoucherRepository;
        this.signatureService = signatureService;
        this.payVoucherModelInstance = payVoucherModelInstance;
        this.creditAndDebitBook = creditAndDebitBook;
        this.fileService = fileService;
        this.historyService = historyService;
        this.creditBookService = creditBookService;
        this.invoiceService = invoiceService;
        this.expenseCategorySupport = expenseCategorySupport;
    }

    @Override
    public Map<String, Object> createVariableMap(PayVoucher form) {
        return form.createVarMap();
    }

    @Override
    public String businessKey(PayVoucher form) {
        return Constants.SERVICE_PAY;
    }

    @Override
    @Transactional
    public PayVoucher apply(PayVoucher form) {
        // 兼容已打开的旧表单，当前任务由新流程实例确定。
        form.setCurrentTask(null);
        form.setExpenseCategoryId(null);
        form.setExpenseCategoryRef(null);
        return super.apply(form);
    }

    @Override
    public List<UserTaskDTO> preview(PayVoucher form) {
        Map<String, Object> variables = createVariableMap(form);
        // 费用分类由财务总监确认，申请预览只展示到该节点。
        variables.put(EXPENSE_APPROVAL_ROUTE, "");
        return this.commonPreview(form, variables, payVoucherModelInstance, form.copyList());
    }

    @Override
    @Transactional
    public void approve(PayVoucher form) {
        try {
            super.approve(form);
        } finally {
            clearAuthUser();
        }
    }

    @Override
    void beforePass(PayVoucher form, PayVoucher entity, Task task) {
        if (!PAY_TASK_FINMGR.equals(task.getTaskDefinitionKey())
                || repositoryService.getBpmnModelInstance(task.getProcessDefinitionId())
                        .getModelElementById(EXPENSE_APPROVAL_GATEWAY) == null) {
            return;
        }
        String categoryId = form.getExpenseCategoryId();
        if (StringUtils.isBlank(categoryId)) {
            throw new BusinessException("请在财务审批时确认费用分类");
        }
        String route = resolveExpenseApprovalRoute(entity, categoryId);
        runtimeService.setVariable(task.getProcessInstanceId(), EXPENSE_APPROVAL_ROUTE, route);
    }

    /** 按费用分类主数据读取支付流程支持的路径编码。 */
    private String resolveExpenseApprovalRoute(PayVoucher voucher, String categoryId) {
        ExpenseCategory category = expenseCategorySupport.fillForApproval(voucher, categoryId);
        String route = StringUtils.stripToNull(category.getApprovalRouteCode());
        if (route == null) {
            throw new BusinessException("费用分类未配置审批路径：" + category.getName());
        }
        if (!EXPENSE_APPROVAL_ROUTES.contains(route)) {
            throw new BusinessException("费用分类的审批路径不适用于款项支付：" + category.getName());
        }
        return route;
    }

    @Override
    public void ensureEntityId(PayVoucher form) {
        ensureProperty(form.getId(), "款项支付审批编号(id)");
    }

    @Override
    public boolean isApproveUser(PayVoucher form) {
        return this.doIsApproveUser(form);
    }

    @Override
    public String notifyLink(String id) {
        return "/wf/pay/detail/" + id;
    }

    @Override
    public List<String> createBriefDesc(PayVoucher entity) {
        return List.of();
    }

    @Override
    ValidationResult beforePreview(PayVoucher form) {
        return ValidationResult.pass();
    }

    @Override
    String getDecision(PayVoucher form) {
        return form.getDecision();
    }

    @Override
    void passHandler(PayVoucher form, Task task) {
        this.commonPassHandler(form, task, form.getComment(), form.getId());
    }

    @Override
    void rejectHandler(PayVoucher form, Task task) {
        this.commonRejectHandler(form, task, form.getComment(), form.getId());
    }

    @Override
    public PayVoucher saveEntity(PayVoucher entity) {
        expenseCategorySupport.fillAndValidate(entity, entity.getExpenseCategoryId());
        return payVoucherRepository.save(entity);
    }

    @Override
    void afterApprove(PayVoucher form) {

    }

    @Override
    void setApprovalResult(PayVoucher form, PayVoucher entity) {
        entity.setDecision(form.getDecision());
        entity.setComment(form.getComment());
        entity.setSubmitUserid(form.getSubmitUserid());
        entity.setSubmitUsername(form.getSubmitUsername());

        if (StringUtils.isNotBlank(form.getPayLevel())) {
            entity.setPayLevel(form.getPayLevel());
        }
        entity.setCheckItemJson(form.getCheckItemJson());
        creditAndDebitBook.setCreditBookProperty(form, entity, entity.getCurrentTaskName());

    }

    @Override
    void setFileListJson(PayVoucher entity, String json) {
        entity.setOtherFileList(json);
    }

    @Override
    String getAttachmentJson(PayVoucher form) {
        return form.getOtherFileList();
    }

    @Override
    void clearEntityId(PayVoucher entity) {
        entity.setId(null);
    }

    @Override
    public PayVoucher load(String id) {
        final PayVoucher entity = payVoucherRepository.findById(id).orElseThrow(() -> new BusinessException("未查询到款项支付单(id=" + id + ")"));
        setActiveTask(entity);
        return entity;
    }


    @Override
    public PayVoucher loadEntityWithCurrentTask(String id) {
        PayVoucher payVoucher = this.load(id);
        setActiveTask(payVoucher);
        return payVoucher;
    }

    @Override
    public String getEntityId(PayVoucher entity) {
        return  entity.getId();
    }

    @Override
    public String getServiceName() {
        return SERVICE_PAY;
    }

    @Override
    public Page<PayVoucher> findAllByQueryPageable(PayVoucherRequestForm requestForm) {
        Pageable pageable = PageRequest.of(requestForm.jpaPage(), requestForm.getLimit(), Sort.by(Sort.Order.desc("createDate")));
        final Page<PayVoucher> page = payVoucherRepository.findAllByQueryPaged(requestForm.getQuery(), requestForm.getState(),
                TimeUtil.toLocalDateTime(requestForm.getStartDate()), TimeUtil.toLocalDateTime(requestForm.getEndDate()), pageable);
        page.getContent().forEach(this::buildActiveTask);
        return page;
    }

    @Override
    public Page<PayVoucher> findMyApplyByQueryPageable(PayVoucherRequestForm requestForm) {
        Pageable pageable = PageRequest.of(requestForm.jpaPage(), requestForm.getLimit(), Sort.by(Sort.Order.desc("createDate")));
        final Page<PayVoucher> page = payVoucherRepository.findUserApplyByQueryPaged(requestForm.getUserid(), requestForm.getQuery(), requestForm.getState(),
                TimeUtil.toLocalDateTime(requestForm.getStartDate()), TimeUtil.toLocalDateTime(requestForm.getEndDate()), pageable);
        page.getContent().forEach(this::buildActiveTask);
        return page;
    }

    @Override
    public Page<PayVoucher> findMyTodoByQueryPageable(PayVoucherRequestForm requestForm) {
        Pageable pageable = PageRequest.of(requestForm.jpaPage(), requestForm.getLimit(), Sort.by(Sort.Order.desc("createDate")));
        final Page<PayVoucher> page = payVoucherRepository.findUserTodoByQueryPaged(requestForm.getUserid(), requestForm.getQuery(), requestForm.getState(),
                TimeUtil.toLocalDateTime(requestForm.getStartDate()), TimeUtil.toLocalDateTime(requestForm.getEndDate()), pageable);
        page.getContent().forEach(this::buildActiveTask);
        return page;
    }

    @Override
    public Page<PayVoucher> findMyDoneByQueryPageable(PayVoucherRequestForm requestForm) {
        Pageable pageable = PageRequest.of(requestForm.jpaPage(), requestForm.getLimit(), Sort.by(Sort.Order.desc("createDate")));
        final Page<PayVoucher> page = payVoucherRepository.findUserDoneByQueryPaged(requestForm.getUserid(), requestForm.getQuery(), requestForm.getState(),
                TimeUtil.toLocalDateTime(requestForm.getStartDate()), TimeUtil.toLocalDateTime(requestForm.getEndDate()), pageable);
        page.getContent().forEach(this::buildActiveTask);
        return page;
    }

    @Override
    public int countMyTodo(PayVoucherRequestForm requestForm) {
        return payVoucherRepository.countTodoByQuery(requestForm.getUserid(), requestForm.getQuery(), requestForm.getTaskDefKey());
    }

    @Override
    public int countMyTodoByRequestForm(RequestForm requestForm) {
        return payVoucherRepository.countTodoByQuery(requestForm.getUserid(), requestForm.getQuery(), requestForm.getTaskDefKey());
    }

    @Override
    public List<PayVoucher> findMyTodoList(RequestForm requestForm) {
        final List<PayVoucher> list = payVoucherRepository.findUserTodoList(requestForm.getUserid(), requestForm.getQuery(), requestForm.getState(),
                TimeUtil.toLocalDateTime(requestForm.getStartDate()), TimeUtil.toLocalDateTime(requestForm.getEndDate()), requestForm.getTaskDefKey());
        list.forEach(this::buildActiveTask);
        return list;
    }

    @Override
    public PayVoucherRequestForm createRequestForm() {
        return new PayVoucherRequestForm();
    }

    @Override
    public List<CreditBook> loadCreditBook() {
        return List.of();
    }

    @Override
    public void writeCreditBook(PayVoucher biz) {
        log.info("写入资金流出记录 -- 支付申请：entityId: {}", biz.getId());
        CreditBook creditBook = CreditBook.create(biz);
        creditBook.setServiceName(SERVICE_PAY);
        creditBookService.saveCreditBook(creditBook);
    }

    @Override
    public PayVoucher clearBizProcessData(PayVoucher form) {
        form.clearData();
        form.setCurrentTask(null);
        return form;
    }


    @Override
    public PayVoucher loadBusiness(String businessId) {
        return payVoucherRepository.findById(businessId).orElse(null);
    }


    public static final String PAY_TASK_MGR = "rbsPay_managers";
    public static final String PAY_TASK_ACC = "rbsPay_acc";
    public static final String PAY_TASK_FINMGR = "rbsPay_finMgr";
    public static final String PAY_TASK_CEO = "rbsPay_ceo";
    public static final String PAY_TASK_CHIEF = "rbsPay_chief";
    public static final String PAY_TASK_CASHIER = "rbsPay_cashier";

    @Override
    public ReimburseExportDTO exportDetail(String id) {
        final PayVoucher entity = load(id);
        ReimburseExportDTO dto = new ReimburseExportDTO(PAY_TASK_MGR, null, null, PAY_TASK_ACC, PAY_TASK_FINMGR, PAY_TASK_CEO, PAY_TASK_CHIEF, PAY_TASK_CASHIER);
        dto.setId(entity.getId());
        dto.setCost(entity.getPayAmount().doubleValue());
        dto.setProject(entity.getProject());
        dto.setReason(entity.getReason());
        dto.setCreateDate(TimeUtil.toYYYY_MM_DDString(entity.getCreateDate()));
        dto.setCreateUsername(entity.getCreateUsername());
        dto.setDeptName(entity.getDepartmentName());
        dto.setTeamName(entity.getTeamName());
        dto.setVoucherNum(entity.getVoucherNum());
        dto.setPayDate(TimeUtil.toYYYY_MM_DDString(entity.getPayDate()));
        dto.setPayLevel(entity.getPayLevel());
        dto.setReceiveUser(entity.getReceiveUser());
        dto.setCompany(entity.getCompany());
        dto.upperCase();
        final String json = entity.getOtherFileList();
        final List<SystemFile> fileList = JsonUtil.toObject(json, new TypeReference<List<SystemFile>>() {});
        if (fileList != null && !fileList.isEmpty()) {
            dto.setAttachmentNum(fileList.size());
        }
        //审批记录
        final List<FlowOperationLog> logs = this.processRecord(id, SERVICE_RBS);
        this.multiMgrProcessRecord(logs, dto);

        //sig
        createProcessRecordSig(dto);
        return dto;
    }

}
