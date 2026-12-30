package com.abt.wf.listener;

import com.abt.wf.config.WorkflowCopyProperties;
import com.abt.wf.entity.Reimburse;
import com.abt.wf.model.WorkflowCopyCandidate;
import com.abt.wf.service.WorkflowCopyService;
import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListenerFactory;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.abt.wf.config.Constants.STATE_DETAIL_PASS;
import static com.abt.wf.config.Constants.STATE_DETAIL_REJECT;
import static com.abt.wf.config.Constants.VAR_KEY_REVOKE;
import static com.abt.wf.model.WorkflowCopyType.REIMBURSE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 验证办结事件的事务边界、派发失败隔离和补漏调用。 */
class WorkflowCopyDispatcherTest {
    private final WorkflowCopyService service = mock(WorkflowCopyService.class);
    private final WorkflowCopyProperties properties = new WorkflowCopyProperties();
    private final WorkflowCopyCandidate candidate = new WorkflowCopyCandidate(
            "process-1", "bill-1", LocalDateTime.of(2026, 11, 30, 12, 0));
    private final TransactionTemplate transaction = new TransactionTemplate(new TestTransactionManager());

    @Test
    void bindsTheDocumentedEnableTime() {
        new ApplicationContextRunner().withUserConfiguration(PropertiesConfiguration.class)
                .withPropertyValues("wf.copy.enabled=true", "wf.copy.enabled-from=2026-11-30T12:00:00")
                .run(context -> {
                    var bound = context.getBean(WorkflowCopyProperties.class);
                    assertTrue(bound.isActive());
                    assertEquals(candidate.endTime(), bound.getEnabledFrom());
                });
    }

    @Test
    void dispatchesOnlyAfterCommitAndRechecksCommittedCompletion() {
        var jobs = new ArrayDeque<Runnable>();
        try (var context = context(jobs::add)) {
            when(service.findCandidate(REIMBURSE, "process-1", "bill-1")).thenReturn(Optional.of(candidate));
            when(service.generate(REIMBURSE, candidate)).thenReturn(List.of(1L));
            transaction.executeWithoutResult(status -> {
                publish(context, STATE_DETAIL_PASS, null);
                assertTrue(jobs.isEmpty());
            });
            assertEquals(1, jobs.size());
            jobs.remove().run();
            var order = inOrder(service);
            order.verify(service).findCandidate(REIMBURSE, "process-1", "bill-1");
            order.verify(service).generate(REIMBURSE, candidate);
            order.verify(service).send(1L);
        }
    }

    @Test
    void rollbackRejectionAndRevocationDoNotDispatch() {
        var jobs = new ArrayDeque<Runnable>();
        try (var context = context(jobs::add)) {
            transaction.executeWithoutResult(status -> {
                publish(context, STATE_DETAIL_PASS, null);
                status.setRollbackOnly();
            });
            transaction.executeWithoutResult(status -> publish(context, STATE_DETAIL_REJECT, null));
            transaction.executeWithoutResult(status -> publish(context, STATE_DETAIL_PASS, "revoke"));
            assertTrue(jobs.isEmpty());
            verifyNoInteractions(service);
        }
    }

    @Test
    void reconcilesAfterDispatchIsRejectedWithoutFailingTheTransaction() {
        var reject = new AtomicBoolean(true);
        Executor executor = job -> {
            if (reject.get()) {
                throw new RejectedExecutionException("test queue is full");
            }
            job.run();
        };
        try (var context = context(executor)) {
            assertDoesNotThrow(() -> transaction.executeWithoutResult(status -> publish(context, STATE_DETAIL_PASS, null)));
            verifyNoInteractions(service);
            reject.set(false);
            when(service.findUnprocessed(REIMBURSE)).thenReturn(List.of(candidate), List.of());
            when(service.generate(REIMBURSE, candidate)).thenReturn(List.of(1L));
            context.getBean(WorkflowCopyDispatcher.class).reconcile();
            verify(service).generate(REIMBURSE, candidate);
            verify(service).send(1L);
        }
    }

    @Test
    void retriesDueDeliveryAndRecordsFailureIndependently() {
        try (var context = context(Runnable::run)) {
            when(service.findDueDeliveries()).thenReturn(List.of(1L, 2L));
            doThrow(new IllegalStateException()).when(service).send(1L);
            context.getBean(WorkflowCopyDispatcher.class).retryDue();
            verify(service).recordDeliveryFailure(1L, "IllegalStateException");
            verify(service).send(2L);
        }
    }

    private AnnotationConfigApplicationContext context(Executor executor) {
        properties.setEnabled(true);
        properties.setEnabledFrom(candidate.endTime().minusDays(1));
        var context = new AnnotationConfigApplicationContext();
        context.registerBean(TransactionalEventListenerFactory.class);
        context.registerBean(WorkflowCopyDispatcher.class, () -> new WorkflowCopyDispatcher(properties, service, executor));
        context.registerBean(WorkflowCopyEventPublisher.class, () -> new WorkflowCopyEventPublisher(properties, context));
        context.refresh();
        return context;
    }

    private void publish(AnnotationConfigApplicationContext context, String businessState, String revoke) {
        Reimburse document = new Reimburse();
        document.setBusinessState(businessState);
        document.setProcessEnd();
        DelegateExecution execution = mock(DelegateExecution.class);
        when(execution.getProcessInstanceId()).thenReturn(candidate.processInstanceId());
        when(execution.getVariable(VAR_KEY_REVOKE)).thenReturn(revoke);
        context.getBean(WorkflowCopyEventPublisher.class)
                .publish(REIMBURSE, execution, candidate.entityId(), document);
    }

    @EnableConfigurationProperties(WorkflowCopyProperties.class)
    static class PropertiesConfiguration {
    }

    /** 提供 Spring 事务同步回调，不访问数据库。 */
    private static class TestTransactionManager extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }
    }
}
