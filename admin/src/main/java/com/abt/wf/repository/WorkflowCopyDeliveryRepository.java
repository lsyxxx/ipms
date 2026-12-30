package com.abt.wf.repository;

import com.abt.wf.entity.WorkflowCopyDelivery;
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

/** 财务抄送投递任务的数据访问。 */
public interface WorkflowCopyDeliveryRepository extends JpaRepository<WorkflowCopyDelivery, Long> {
    String DELIVERY_FILTER = """
            from WorkflowCopyDelivery r
            left join WorkflowCopyCase c on c.processInstanceId = r.mainId
            left join SystemMessage m on m.id = r.messageId
            where (:processInstanceId is null or r.mainId = :processInstanceId)
              and (:recipientId is null or r.userId = :recipientId)
              and (:documentNo is null or c.entityId like :documentNo escape '!')
              and (:processKey is null or c.processKey = :processKey)
              and (:content is null or m.content like :content escape '!')
              and (:status is null or r.status = :status)
              and (:sentFrom is null or r.sentTime >= :sentFrom)
              and (:sentBefore is null or r.sentTime < :sentBefore)
            """;

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from WorkflowCopyDelivery r where r.id = :id")
    Optional<WorkflowCopyDelivery> findForUpdate(Long id);

    @Query("""
            select r.id from WorkflowCopyDelivery r
            where r.status in :statuses and r.nextAttemptTime <= :now
            order by r.nextAttemptTime, r.id
            """)
    List<Long> findDue(Collection<WorkflowCopyStatus> statuses, LocalDateTime now, Pageable pageable);

    @Query("select r.id from WorkflowCopyDelivery r where r.mainId = :mainId and r.status = :status order by r.id")
    List<Long> findIdsByMainIdAndStatus(String mainId, WorkflowCopyStatus status);

    @Query(value = """
            select r.id as id, r.mainId as processInstanceId, r.userId as userId, r.status as status,
                   r.failureCount as failureCount, r.lastAttemptTime as lastAttemptTime,
                   r.nextAttemptTime as nextAttemptTime, r.lastError as lastError, r.sentTime as sentTime,
                   r.messageId as messageId, m.toName as recipientName, c.entityId as documentNo,
                   c.processKey as processKey, m.content as content
            """ + DELIVERY_FILTER, countQuery = "select count(r) " + DELIVERY_FILTER)
    Page<DeliveryRow> findPage(String processInstanceId, String recipientId, String documentNo, String processKey,
                               String content, WorkflowCopyStatus status, LocalDateTime sentFrom,
                               LocalDateTime sentBefore, Pageable pageable);

    /** 投递明细及关联单据、消息字段。 */
    interface DeliveryRow {
        Long getId();
        String getProcessInstanceId();
        String getUserId();
        WorkflowCopyStatus getStatus();
        int getFailureCount();
        LocalDateTime getLastAttemptTime();
        LocalDateTime getNextAttemptTime();
        String getLastError();
        LocalDateTime getSentTime();
        String getMessageId();
        String getRecipientName();
        String getDocumentNo();
        String getProcessKey();
        String getContent();
    }
}
