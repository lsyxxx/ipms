package com.abt.wf.repository;

import com.abt.wf.config.Constants;
import com.abt.wf.entity.WorkflowCopyCase;
import com.abt.wf.entity.act.ActHiProcInst;
import com.abt.wf.model.WorkflowCopyCandidate;
import com.abt.wf.model.WorkflowCopyType;
import com.abt.wf.entity.WorkflowBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.camunda.bpm.engine.history.HistoricProcessInstance;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** 以已提交的业务状态与 Camunda 历史状态查询可抄送的流程。 */
@Repository
@RequiredArgsConstructor
public class WorkflowCopyCandidateRepository {
    private final EntityManager entityManager;

    public WorkflowBase findDocument(WorkflowCopyType type, String entityId) {
        return entityManager.find(type.getEntityClass(), entityId);
    }

    public void insertCase(WorkflowCopyCase copyCase) {
        entityManager.persist(copyCase);
        entityManager.flush();
    }

    public Optional<WorkflowCopyCandidate> findOne(WorkflowCopyType type, LocalDateTime enabledFrom,
                                                   String processInstanceId, String entityId) {
        return find(type, enabledFrom, processInstanceId, entityId, 1).stream().findFirst();
    }

    public List<WorkflowCopyCandidate> findUnprocessed(WorkflowCopyType type, LocalDateTime enabledFrom, int limit) {
        return find(type, enabledFrom, null, null, limit);
    }

    private List<WorkflowCopyCandidate> find(WorkflowCopyType type, LocalDateTime enabledFrom,
                                             String processInstanceId, String entityId, int limit) {
        var cb = entityManager.getCriteriaBuilder();
        var query = cb.createQuery(WorkflowCopyCandidate.class);
        var history = query.from(ActHiProcInst.class);
        var document = query.from(type.getEntityClass());
        List<Predicate> conditions = new ArrayList<>(List.of(
                cb.equal(document.get("processInstanceId"), history.get("procInstId")),
                cb.equal(history.get("procDefKey"), type.getKey()),
                cb.equal(history.get("state"), HistoricProcessInstance.STATE_COMPLETED),
                cb.isNull(history.get("deleteReason")),
                cb.greaterThanOrEqualTo(history.<LocalDateTime>get("endTime"), enabledFrom),
                cb.equal(document.get("businessState"), Constants.STATE_DETAIL_PASS),
                cb.isTrue(document.get("isFinished")),
                cb.or(cb.isFalse(document.get("isDelete")), cb.isNull(document.get("isDelete")))));
        if (processInstanceId == null) {
            var processed = query.subquery(Integer.class);
            var existing = processed.from(WorkflowCopyCase.class);
            processed.select(cb.literal(1))
                    .where(cb.equal(existing.get("processInstanceId"), history.get("procInstId")));
            conditions.add(cb.not(cb.exists(processed)));
        } else {
            conditions.add(cb.equal(history.get("procInstId"), processInstanceId));
            conditions.add(cb.equal(document.get("id"), entityId));
        }
        query.select(cb.construct(WorkflowCopyCandidate.class, history.get("procInstId"),
                        document.get("id"), history.get("endTime")))
                .where(conditions.toArray(Predicate[]::new))
                .orderBy(cb.asc(history.get("endTime")), cb.asc(history.get("procInstId")));
        return entityManager.createQuery(query).setMaxResults(limit).getResultList();
    }
}
