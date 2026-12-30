package com.abt.sys.repository;

import com.abt.sys.model.entity.WeChatOfficialAccountBinding;
import java.time.LocalDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

/** 微信服务号绑定记录的数据访问。 */
public interface WeChatOfficialAccountBindingRepository extends JpaRepository<WeChatOfficialAccountBinding, Long> {
    @Query("SELECT b.followed FROM WeChatOfficialAccountBinding b WHERE b.appId = :appId AND b.userId = :userId")
    Optional<Boolean> findFollowedByAppIdAndUserId(String appId, String userId);

    Optional<WeChatOfficialAccountBinding> findByAppIdAndUserIdAndFollowedTrue(String appId, String userId);

    @Query("""
            select b.id as id, u.account as account, u.name as name, b.openId as openId,
                   b.followed as followed, b.boundTime as boundTime
            from WeChatOfficialAccountBinding b left join TUser u on u.id = b.userId
            where b.appId = :appId and (:keyword is null or u.account like :keyword escape '!'
                 or u.name like :keyword escape '!' or b.openId like :keyword escape '!')
            """)
    Page<AdminRow> findAdminPage(String appId, String keyword, Pageable pageable);

    interface AdminRow {
        Long getId();
        String getAccount();
        String getName();
        String getOpenId();
        boolean getFollowed();
        LocalDateTime getBoundTime();
    }

    Optional<WeChatOfficialAccountBinding> findByIdAndAppId(Long id, String appId);

    Optional<WeChatOfficialAccountBinding> findByAppIdAndOpenId(String appId, String openId);

    boolean existsByAppIdAndOpenId(String appId, String openId);

    boolean existsByAppIdAndUserId(String appId, String userId);

    @Modifying
    @Query("UPDATE WeChatOfficialAccountBinding b SET b.followed = :followed WHERE b.appId = :appId AND b.openId = :openId")
    void updateFollowStatus(String appId, String openId, boolean followed);

    @Modifying
    @Query("DELETE FROM WeChatOfficialAccountBinding b WHERE b.appId = :appId AND b.userId = :userId")
    void deleteBinding(String appId, String userId);
}
