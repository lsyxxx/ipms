package com.abt.wf.service;

import com.abt.wf.model.WorkflowCopyCandidate;
import com.abt.wf.model.WorkflowCopyModels.*;
import com.abt.wf.model.WorkflowCopyType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

/** 财务抄送配置、任务管理和后台处理。 */
public interface WorkflowCopyService {
    List<ConfigView> findConfigs();
    ConfigView saveConfig(ConfigRequest request);
    Page<CaseView> findCases(String processInstanceId, Pageable pageable);
    Page<DeliveryView> findDeliveries(DeliveryQuery filter, Pageable pageable);
    Page<MessageView> findMessages(boolean unreadOnly, String processKey, Pageable pageable);
    List<MessageView> findMessagesByIds(List<String> ids);
    UnreadCountView findUnreadCount();
    void readMessage(String id);
    void retryDelivery(Long taskId);

    Optional<WorkflowCopyCandidate> findCandidate(WorkflowCopyType type, String processInstanceId, String entityId);
    List<WorkflowCopyCandidate> findUnprocessed(WorkflowCopyType type);
    List<String> findDueCases();
    List<Long> findDueDeliveries();
    List<Long> generate(WorkflowCopyType type, WorkflowCopyCandidate candidate);
    List<Long> retryGeneration(String processInstanceId);
    void recordGenerationFailure(WorkflowCopyType type, WorkflowCopyCandidate candidate, String error);
    void recordGenerationFailure(String processInstanceId, String error);
    void send(Long taskId);
    void recordDeliveryFailure(Long taskId, String error);
}
