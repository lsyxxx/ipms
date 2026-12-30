package com.abt.wf.listener;

import com.abt.wf.config.Constants;
import com.abt.wf.config.WorkflowCopyProperties;
import com.abt.wf.entity.WorkflowBase;
import com.abt.wf.model.WorkflowCopyFinishedEvent;
import com.abt.wf.model.WorkflowCopyType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 在财务流程办结时登记事务提交后的抄送事件。 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WorkflowCopyEventPublisher {
    private final WorkflowCopyProperties properties;
    private final ApplicationEventPublisher publisher;

    void publish(WorkflowCopyType type, DelegateExecution execution, String entityId, WorkflowBase document) {
        if (!properties.isActive() || !document.isFinished() || document.isDelete()
                || !Constants.STATE_DETAIL_PASS.equals(document.getBusinessState())) {
            return;
        }
        try {
            if (execution.getVariable(Constants.VAR_KEY_REVOKE) != null) {
                return;
            }
            if (!TransactionSynchronizationManager.isActualTransactionActive()
                    || !TransactionSynchronizationManager.isSynchronizationActive()) {
                log.warn("财务抄送未登记提交后回调，交由定时核对，流程实例ID={}", execution.getProcessInstanceId());
                return;
            }
            publisher.publishEvent(new WorkflowCopyFinishedEvent(type, execution.getProcessInstanceId(), entityId));
        } catch (Exception exception) {
            log.error("财务抄送事件登记失败，流程类型={}，单据ID={}", type.getKey(), entityId, exception);
        }
    }
}
