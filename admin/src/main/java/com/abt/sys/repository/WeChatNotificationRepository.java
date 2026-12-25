package com.abt.sys.repository;

import com.abt.sys.model.dto.WeChatNotificationStatus.State;
import com.abt.sys.model.dto.WeChatNotificationEvent.Kind;
import com.abt.sys.model.entity.WeChatNotification;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** 微信通知队列、发送结果和员工查询的数据访问。 */
public interface WeChatNotificationRepository extends JpaRepository<WeChatNotification, Long> {
    Optional<WeChatNotification> findByAppIdAndEventKeyAndUserId(String appId, String eventKey, String userId);

    Optional<WeChatNotification> findByIdAndAppIdAndUserId(Long id, String appId, String userId);

    boolean existsByAppIdAndKindAndSourceIdAndIdGreaterThan(String appId, Kind kind, String sourceId, Long id);

    @Query("""
            SELECT DISTINCT n.state FROM WeChatNotification n
            WHERE n.appId = :appId AND n.sourceId = :sourceId AND n.userId = :userId
            AND n.id < :id AND n.kind IN :kinds
            AND (n.state IN :states OR n.weChatMessageId IS NOT NULL)
            """)
    List<State> findEarlierTodoSendStates(String appId, String sourceId, String userId, Long id,
                                          List<Kind> kinds, List<State> states);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT n FROM WeChatNotification n WHERE n.id = :id")
    Optional<WeChatNotification> findForUpdate(Long id);

    @Query("""
            SELECT n.id FROM WeChatNotification n
            WHERE n.appId = :appId AND n.state IN :states AND n.kind IN :kinds AND n.nextAttemptTime <= :now
            ORDER BY n.nextAttemptTime, n.id
            """)
    List<Long> findDue(String appId, List<State> states, List<Kind> kinds, LocalDateTime now, Pageable pageable);

    @Modifying
    @Query("""
            UPDATE WeChatNotification n SET n.state = :unknown, n.updateTime = :now,
                n.resultMessage = :reason
            WHERE n.appId = :appId AND n.state = :sending AND n.updateTime <= :deadline
            """)
    int expireSending(String appId, State sending, State unknown, LocalDateTime deadline, LocalDateTime now, String reason);

    @Query("""
            SELECT n.id FROM WeChatNotification n WHERE n.appId = :appId AND n.state = :accepted
            AND EXISTS (SELECT r.id FROM WeChatNotificationReceipt r
                        WHERE r.appId = n.appId AND r.weChatMessageId = n.weChatMessageId)
            ORDER BY n.id
            """)
    List<Long> findAcceptedWithReceipt(String appId, State accepted, Pageable pageable);
}
