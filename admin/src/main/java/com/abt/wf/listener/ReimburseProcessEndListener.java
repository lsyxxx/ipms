package com.abt.wf.listener;

import com.abt.common.model.User;
import com.abt.sys.config.SystemConstants;
import com.abt.sys.exception.BusinessException;
import com.abt.sys.model.entity.SystemMessage;
import com.abt.sys.service.SystemMessageService;
import com.abt.sys.service.UserService;
import com.abt.wf.config.Constants;
import com.abt.wf.model.WorkflowCopyType;
import com.abt.wf.config.WorkFlowConfig;
import com.abt.wf.entity.Reimburse;
import com.abt.wf.service.ReimburseService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.ExecutionListener;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * 报销业务流程结束
 */
@Component
@Slf4j
public class ReimburseProcessEndListener implements ExecutionListener {
    private final WorkflowCopyEventPublisher copyEvents;
    private final ReimburseService reimburseService;
    private final SystemMessageService systemMessageService;
    private final UserService userService;

    public ReimburseProcessEndListener(ReimburseService reimburseService, SystemMessageService systemMessageService,
                                       @Qualifier("sqlServerUserService") UserService userService,
                                       WorkflowCopyEventPublisher copyEvents) {
        this.copyEvents = copyEvents;
        this.reimburseService = reimburseService;
        this.systemMessageService = systemMessageService;
        this.userService = userService;
    }


    @Override
    public void notify(DelegateExecution execution) {
        log.info("报销业务流程结束 -- 流程id: {}", execution.getProcessInstanceId());
        Object obj = execution.getVariable(Constants.VAR_KEY_ENTITY);
        Object revoke = execution.getVariable(Constants.VAR_KEY_REVOKE);
        String entityId = "";
        if (obj == null) {
            log.error("流程参数中未保存业务实体id! 流程实例id: {}", execution.getProcessInstanceId());
        } else {
            entityId = obj.toString();
            try {
                Reimburse rbs = reimburseService.load(entityId);
                //判断流程状态
                if (Constants.STATE_DETAIL_ACTIVE.equals(rbs.getBusinessState())) {
                    //表示之前一直正常通过，特殊状态在业务中已更改状态
                    rbs.setBusinessState(Constants.STATE_DETAIL_PASS);
                    rbs.setProcessState("COMPLETED");
                }
                rbs.setProcessEnd();
                reimburseService.saveEntity(rbs);

                //资金流出记录，只有流程结束且通过的才记录
                if ("COMPLETED".equals(rbs.getProcessState())
                        && Constants.STATE_DETAIL_PASS.equals(rbs.getBusinessState())
                        && revoke == null) {
                    reimburseService.writeCreditBook(rbs);
                } else {
                    log.info("流程未通过或异常结束, 不记录资金流出记录");
                }
                copyEvents.publish(WorkflowCopyType.REIMBURSE, execution, entityId, rbs);
            } catch (Exception e) {
                log.error(e.getMessage(), e);
            }

        }
        log.info("报销业务流程监听器结束....");
    }
}
