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

    Page<WorkflowCopyDelivery> findByMainId(String mainId, Pageable pageable);
}
