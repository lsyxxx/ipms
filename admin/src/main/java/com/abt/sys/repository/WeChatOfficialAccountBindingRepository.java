package com.abt.sys.repository;

import com.abt.sys.model.entity.WeChatOfficialAccountBinding;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

/** 微信服务号绑定记录的数据访问。 */
public interface WeChatOfficialAccountBindingRepository extends JpaRepository<WeChatOfficialAccountBinding, Long> {
    boolean existsByAppIdAndUserId(String appId, String userId);

    boolean existsByAppIdAndOpenId(String appId, String openId);

    Optional<WeChatOfficialAccountBinding> findByAppIdAndUserIdAndFollowedTrue(String appId, String userId);

    @Modifying
    @Query("UPDATE WeChatOfficialAccountBinding b SET b.followed = :followed WHERE b.appId = :appId AND b.openId = :openId")
    void updateFollowStatus(String appId, String openId, boolean followed);

    @Modifying
    @Query("DELETE FROM WeChatOfficialAccountBinding b WHERE b.appId = :appId AND b.userId = :userId")
    void deleteBinding(String appId, String userId);
}
