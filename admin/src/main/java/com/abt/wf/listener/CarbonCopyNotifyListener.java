package com.abt.wf.listener;

import com.abt.common.model.User;
import com.abt.common.util.JsonUtil;
import com.abt.sys.model.entity.SystemMessage;
import com.abt.sys.service.SystemMessageService;
import com.abt.sys.service.UserService;
import com.abt.wf.util.WorkFlowUtil;
import com.abt.wf.model.WorkflowSummary;
import com.fasterxml.jackson.core.JsonProcessingException;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.DelegateTask;
import org.camunda.bpm.engine.delegate.ExecutionListener;
import org.camunda.bpm.engine.delegate.TaskListener;
import org.hibernate.jdbc.Work;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.core.parameters.P;
import org.springframework.stereotype.Component;

import java.util.List;

import static com.abt.wf.config.Constants.*;

/**
 * 抄送消息
 */
@Component
@Slf4j
public class CarbonCopyNotifyListener implements ExecutionListener {

    private final SystemMessageService systemMessageService;
    private final UserService userService;

    public CarbonCopyNotifyListener(SystemMessageService systemMessageService, @Qualifier("sqlServerUserService") UserService userService) {
        this.systemMessageService = systemMessageService;
        this.userService = userService;
    }

    @Override
    public void notify(DelegateExecution execution) throws Exception {
        try {
            final Object obj = execution.getVariable(KEY_NOTIFY_USERS);
            if (obj == null) {
                return;
            }
            final String result = WorkFlowUtil.getStringVariable(execution, VAR_KEY_APPR_RESULT);
            if (DECISION_REJECT.equals(result)) {
                //被拒绝的不抄送
                return;
            }
            final String starter = WorkFlowUtil.getStringVariable(execution, KEY_STARTER);
            User su;
            String uname = "";
            if (StringUtils.isNotBlank(starter)) {
                su = userService.getSimpleUserInfo(starter);
                uname = su.getUsername() + "的";
            }

            List<User> notifyUsers = (List<User>) obj;
            String entityId = WorkFlowUtil.getStringVariable(execution, VAR_KEY_ENTITY);
            String defKey = WorkFlowUtil.getProcessDefinitionKey(execution);
            String snapshot = WorkFlowUtil.getStringVariable(execution, WorkflowSummary.VARIABLE);
            String content = String.format("%s%s审批流程已完成，请查看", uname, defKey);
            if (StringUtils.isNotBlank(snapshot)) {
                try {
                    WorkflowSummary summary = (WorkflowSummary) JsonUtil.toObject(snapshot, WorkflowSummary.class);
                    if (summary != null) content = summary.approvedCopyContent(null);
                } catch (JsonProcessingException ex) {
                    log.warn("无法读取流程抄送摘要，流程实例ID={}", execution.getProcessInstanceId());
                }
            }
            for (User user : notifyUsers) {
                final SystemMessage copyMsg = systemMessageService.createDefaultCopyMessage(user.getId(), user.getUsername(), "", content, defKey);
                copyMsg.setTitle("抄送提醒");
                copyMsg.setEntityId(entityId);
                copyMsg.setWorkflowSummary(snapshot);
                systemMessageService.sendMessage(copyMsg);
            }
        } catch (Exception e) {
            log.error(e.getMessage(), e);
            //出问题不能影响流程正常运行;
        }
    }
}
