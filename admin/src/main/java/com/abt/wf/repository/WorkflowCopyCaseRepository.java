package com.abt.wf.repository;

import com.abt.wf.entity.WorkflowCopyCase;
import com.abt.wf.model.WorkflowCopyStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** 财务抄送实例生成记录的数据访问。 */
public interface WorkflowCopyCaseRepository extends JpaRepository<WorkflowCopyCase, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from WorkflowCopyCase r where r.processInstanceId = :id")
    Optional<WorkflowCopyCase> findForUpdate(String id);

    @Query("""
            select r.processInstanceId from WorkflowCopyCase r
            where r.status in :statuses and r.nextAttemptTime <= :now
            order by r.nextAttemptTime, r.processInstanceId
            """)
    List<String> findDue(Collection<WorkflowCopyStatus> statuses, LocalDateTime now, Pageable pageable);

    @Query("""
            select d.messageId as messageId, c as copyCase
            from WorkflowCopyDelivery d join WorkflowCopyCase c on c.processInstanceId = d.mainId
            where d.userId = :userId and d.messageId in :messageIds and c.content is not null
            """)
    List<MessageSnapshot> findMessageSnapshots(String userId, Collection<String> messageIds);

    interface MessageSnapshot {
        String getMessageId();
        WorkflowCopyCase getCopyCase();
    }

    Page<WorkflowCopyCase> findByProcessInstanceId(String processInstanceId, Pageable pageable);
}
