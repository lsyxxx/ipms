package com.abt.sys.repository;

import com.abt.sys.model.entity.SystemMessage;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface SystemMessageRepository extends JpaRepository<SystemMessage, String> {
    Optional<SystemMessage> findByIdAndToIdAndTypeIdAndToStatusIn(String id, String toId, String typeId, List<Integer> statuses);

    List<SystemMessage> findByIdInAndToIdAndTypeIdAndToStatusIn(
            List<String> ids, String toId, String typeId, List<Integer> statuses);

    @Query("""
            select s from SystemMessage s
            where s.toId = :userId and s.typeId = :typeId and s.toStatus in :statuses
            and (:processKey is null or s.service = :processKey)
            """)
    Page<SystemMessage> findCopyPage(String userId, String typeId, List<Integer> statuses,
                                     String processKey, Pageable pageable);

    @Query("""
            select s.service as processKey, count(s) as unreadCount
            from SystemMessage s
            where s.toId = :userId and s.typeId = :typeId and s.toStatus = :unread
            group by s.service
            """)
    List<CopyUnreadCount> countCopyUnreadByProcess(String userId, String typeId, int unread);

    /** 单个流程类型的抄送未查看数。 */
    interface CopyUnreadCount {
        String getProcessKey();
        long getUnreadCount();
    }

    @Modifying
    @Query("""
            update SystemMessage s set s.toStatus = :read, s.readTime = coalesce(s.readTime, :readTime)
            where s.id = :id and s.toId = :userId and s.typeId = :typeId and s.toStatus = :unread
            """)
    int readCopy(String id, String userId, String typeId, int unread, int read, LocalDateTime readTime);

    boolean existsByIdAndToIdAndTypeIdAndToStatus(String id, String userId, String typeId, int status);

    @Query("""
    select s from SystemMessage s
    where (s.toId = :toId)
    and (:toStatus is null or s.toStatus = :toStatus)
    and ('all' in :typeIds or s.typeId in :typeIds)
    and (:startDate is null or s.createTime >= :startDate)
    and (:endDate is null or s.createTime <= :endDate)
    and (s.toId = :viewerId or s.typeId is null or s.typeId not in ('COPY_MSG', '抄送'))
""")
    Page<SystemMessage> findAllBy(String toId, String viewerId, List<String> typeIds, Integer toStatus, LocalDateTime startDate, LocalDateTime endDate, Pageable pageable);

    @Query("""
    select s from SystemMessage s
    where (s.toId = :toId)
    and (:toStatus is null or s.toStatus = :toStatus)
    and ('all' in :typeIds or s.typeId in :typeIds)
    and (:startDate is null or s.createTime >= :startDate)
    and (:endDate is null or s.createTime <= :endDate)
    and s.service != 'testTask'
    and (s.toId = :viewerId or s.typeId is null or s.typeId not in ('COPY_MSG', '抄送'))
""")
    Page<SystemMessage> findCommonMessage(String toId, String viewerId, List<String> typeIds, Integer toStatus, LocalDateTime startDate, LocalDateTime endDate, Pageable pageable);

    @Query("""
    select s from SystemMessage s
    where (s.toId = :toId)
    and (:toStatus is null or s.toStatus = :toStatus)
    and ('all' in :typeIds or s.typeId in :typeIds)
    and (:startDate is null or s.createTime >= :startDate)
    and (:endDate is null or s.createTime <= :endDate)
    and s.service = 'testTask'
""")
    Page<SystemMessage> findTestTaskMessage(String toId, List<String> typeIds, Integer toStatus, LocalDateTime startDate, LocalDateTime endDate, Pageable pageable);



    @Query("""
            update SystemMessage s set s.toStatus = 1, s.readTime = :readTime where s.id = :id
            and (s.typeId is null or s.typeId not in ('COPY_MSG', '抄送')
                 or (s.toId = :viewerId and s.toStatus = 0))
            """)
    @Modifying
    @Transactional
    void updateReadById(LocalDateTime readTime, String id, String viewerId);

    @Query("""
            update SystemMessage s set s.toStatus = 1, s.readTime = :readTime where s.toId = :toId
            and (s.typeId is null or s.typeId not in ('COPY_MSG', '抄送') or s.toStatus = 0)
            """)
    @Modifying
    @Transactional
    void updateReadAllByToId(String toId, LocalDateTime readTime);
}
