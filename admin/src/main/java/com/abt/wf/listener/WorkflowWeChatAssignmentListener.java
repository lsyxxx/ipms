package com.abt.wf.listener;

import com.abt.sys.config.WeChatNotificationProperties;
import com.abt.sys.model.dto.WeChatNotificationEvent;
import com.abt.sys.service.WeChatNotificationService;
import com.abt.wf.model.WorkflowNotificationType;
import com.abt.wf.util.WorkFlowUtil;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.camunda.bpm.engine.delegate.DelegateTask;
import org.camunda.bpm.engine.delegate.TaskListener;
import org.camunda.bpm.engine.impl.persistence.entity.TaskEntity;
import org.springframework.stereotype.Component;

/** 在事务内登记分配给员工的 OA 待办，网络发送交给后台队列。 */
@Component
@RequiredArgsConstructor
public class WorkflowWeChatAssignmentListener implements TaskListener {
    private final WeChatNotificationService notifications;
    private final WeChatNotificationProperties properties;

    @Override
    public void notify(DelegateTask task) {
        if (!properties.isEnabled() || StringUtils.isBlank(task.getId())
                || StringUtils.isBlank(task.getProcessDefinitionId())
                || StringUtils.endsWith(task.getTaskDefinitionKey(), "_apply")) {
            return;
        }
        String processKey = WorkFlowUtil.getProcessDefinitionKey(task);
        WorkflowNotificationType type = WorkflowNotificationType.fromKey(processKey);
        if (type == null) {
            return;
        }
        if (EVENTNAME_CREATE.equals(task.getEventName())) {
            if (StringUtils.isBlank(task.getAssignee())) {
                task.getCandidates().stream().map(link -> link.getUserId()).filter(StringUtils::isNotBlank).distinct()
                        .forEach(userId -> enqueue(task, processKey, type, userId, WeChatNotificationEvent.Kind.TODO_CANDIDATE,
                                "TODO_CANDIDATE:" + task.getId()));
            }
        } else if (StringUtils.isNotBlank(task.getAssignee())) {
            int revision = task instanceof TaskEntity entity ? entity.getRevision() : 0;
            enqueue(task, processKey, type, task.getAssignee(), WeChatNotificationEvent.Kind.TODO,
                    "TODO:" + task.getId() + ":" + revision);
        }
    }

    private void enqueue(DelegateTask task, String processKey, WorkflowNotificationType type, String userId,
                         WeChatNotificationEvent.Kind kind, String eventKey) {
        notifications.enqueue(new WeChatNotificationEvent(kind, task.getId(), eventKey, userId,
                processKey, type.name(), task.getName(), null));
    }
}
