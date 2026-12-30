package com.abt.sys.repository;

import com.abt.sys.model.entity.WeChatOfficialAccountUnionBinding;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

/** Locks each identity while joining a login request to the service-account event. */
public interface WeChatOfficialAccountUnionBindingRepository
        extends JpaRepository<WeChatOfficialAccountUnionBinding, String> {

    @Query(value = """
            SELECT identity_key, app_id, open_id, user_id, expires_at
            FROM dbo.wx_oa_union_binding WITH (UPDLOCK, HOLDLOCK)
            WHERE identity_key = :id
            """, nativeQuery = true)
    Optional<WeChatOfficialAccountUnionBinding> findForBinding(String id);

    @Modifying
    @Query("update WeChatOfficialAccountUnionBinding b set b.openId = null where b.appId = :appId and b.openId = :openId")
    void clearFollower(String appId, String openId);

    @Modifying
    @Query("""
            update WeChatOfficialAccountUnionBinding b set b.userId = null, b.expiresAt = null
            where b.appId = :appId and b.userId = :userId
            """)
    void clearRequests(String appId, String userId);
}
