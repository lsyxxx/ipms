package com.abt.sys.repository;

import com.abt.sys.model.entity.WeChatOfficialAccountBindingCode;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.Optional;

/** 绑定码读写及同一绑定请求的互斥处理。 */
public interface WeChatOfficialAccountBindingCodeRepository
        extends JpaRepository<WeChatOfficialAccountBindingCode, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM WeChatOfficialAccountBindingCode c WHERE c.code = :code AND c.appId = :appId")
    Optional<WeChatOfficialAccountBindingCode> findForUpdate(String code, String appId);

    @Modifying
    @Query("DELETE FROM WeChatOfficialAccountBindingCode c WHERE c.expiresAt <= :now")
    void deleteExpired(LocalDateTime now);

    @Modifying
    @Query("DELETE FROM WeChatOfficialAccountBindingCode c WHERE c.appId = :appId AND c.userId = :userId")
    void deleteForUser(String appId, String userId);

    @Modifying
    @Query("UPDATE WeChatOfficialAccountBindingCode c SET c.openId = NULL WHERE c.appId = :appId AND c.openId = :openId")
    void clearVerifiedSender(String appId, String openId);
}
