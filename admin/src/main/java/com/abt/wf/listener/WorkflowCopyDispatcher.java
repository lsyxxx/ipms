package com.abt.wf.listener;

import com.abt.wf.config.WorkflowCopyProperties;
import com.abt.wf.model.WorkflowCopyCandidate;
import com.abt.wf.model.WorkflowCopyFinishedEvent;
import com.abt.wf.model.WorkflowCopyType;
import com.abt.wf.service.WorkflowCopyService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/** 调度事务提交后的抄送、失败重试和已办结实例的定时核对。 */
@Component
@Slf4j
public class WorkflowCopyDispatcher {
    private static final int MAX_RECONCILE_BATCHES = 10;

    private final WorkflowCopyProperties properties;
    private final WorkflowCopyService service;
    private final Executor executor;
    private final AtomicBoolean retryRunning = new AtomicBoolean();
    private final AtomicBoolean reconcileRunning = new AtomicBoolean();

    public WorkflowCopyDispatcher(WorkflowCopyProperties properties, WorkflowCopyService service,
                                  @Qualifier("workflowCopyExecutor") Executor executor) {
        this.properties = properties;
        this.service = service;
        this.executor = executor;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onFinished(WorkflowCopyFinishedEvent event) {
        try {
            executor.execute(() -> handleFinished(event));
        } catch (RuntimeException exception) {
            log.error("财务抄送事件派发失败，交由定时核对，流程实例ID={}", event.processInstanceId(), exception);
        }
    }

    private void handleFinished(WorkflowCopyFinishedEvent event) {
        try {
            service.findCandidate(event.type(), event.processInstanceId(), event.entityId())
                    .ifPresent(candidate -> generateAndSend(event.type(), candidate));
        } catch (Exception exception) {
            log.error("财务抄送办结复核失败，流程实例ID={}", event.processInstanceId(), exception);
        }
    }

    @Scheduled(initialDelayString = "${wf.copy.reconcile-initial-delay-ms:10000}",
            fixedDelayString = "${wf.copy.reconcile-interval-ms:900000}")
    public void reconcile() {
        schedule(reconcileRunning, "补漏", () -> {
            for (WorkflowCopyType type : WorkflowCopyType.values()) {
                try {
                    reconcileType(type);
                } catch (Exception exception) {
                    log.error("财务抄送补漏查询失败，流程类型={}", type.getKey(), exception);
                }
            }
        });
    }

    @Scheduled(initialDelayString = "${wf.copy.retry-interval-ms:5000}",
            fixedDelayString = "${wf.copy.retry-interval-ms:5000}")
    public void retryDue() {
        schedule(retryRunning, "重试", () -> {
            service.findDueDeliveries().forEach(this::send);
            service.findDueCases().forEach(this::retryGeneration);
        });
    }

    private void reconcileType(WorkflowCopyType type) {
        List<WorkflowCopyCandidate> previous = List.of();
        for (int batch = 0; batch < MAX_RECONCILE_BATCHES; batch++) {
            List<WorkflowCopyCandidate> candidates = service.findUnprocessed(type);
            if (candidates.isEmpty() || candidates.equals(previous)) {
                return;
            }
            candidates.forEach(candidate -> generateAndSend(type, candidate));
            previous = candidates;
        }
        log.warn("财务抄送补漏达到本轮批次上限，流程类型={}", type.getKey());
    }

    private void schedule(AtomicBoolean running, String job, Runnable action) {
        if (!properties.isActive() || !running.compareAndSet(false, true)) {
            return;
        }
        try {
            executor.execute(() -> {
                try {
                    action.run();
                } catch (Exception exception) {
                    log.error("财务抄送定时任务失败，任务={}", job, exception);
                } finally {
                    running.set(false);
                }
            });
        } catch (RuntimeException exception) {
            running.set(false);
            log.error("财务抄送定时任务派发失败，任务={}", job, exception);
        }
    }

    private void generateAndSend(WorkflowCopyType type, WorkflowCopyCandidate candidate) {
        try {
            service.generate(type, candidate).forEach(this::send);
        } catch (Exception exception) {
            log.error("财务抄送生成失败，流程实例ID={}", candidate.processInstanceId(), exception);
            recordFailure(() -> service.recordGenerationFailure(type, candidate, describe(exception)),
                    candidate.processInstanceId());
        }
    }

    private void retryGeneration(String instanceId) {
        try {
            service.retryGeneration(instanceId).forEach(this::send);
        } catch (Exception exception) {
            log.error("财务抄送重新生成失败，流程实例ID={}", instanceId, exception);
            recordFailure(() -> service.recordGenerationFailure(instanceId, describe(exception)), instanceId);
        }
    }

    private void send(Long taskId) {
        try {
            service.send(taskId);
        } catch (Exception exception) {
            log.error("财务抄送投递失败，任务ID={}", taskId, exception);
            recordFailure(() -> service.recordDeliveryFailure(taskId, describe(exception)), taskId);
        }
    }

    private void recordFailure(Runnable record, Object id) {
        try {
            record.run();
        } catch (Exception exception) {
            log.error("财务抄送失败记录保存失败，记录ID={}", id, exception);
        }
    }

    private String describe(Exception exception) {
        Throwable cause = exception;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        if (cause instanceof SQLException sql) {
            return "数据库错误 " + sql.getErrorCode() + "（" + sql.getSQLState() + "）";
        }
        return cause.getClass().getSimpleName();
    }
}
