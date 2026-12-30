package com.abt.sys.repository;

import com.abt.sys.model.entity.WeChatOfficialAccountBindQr;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

/** 扫码绑定请求使用数据库锁串行处理。 */
public interface WeChatOfficialAccountBindQrRepository extends JpaRepository<WeChatOfficialAccountBindQr, String> {
    String LOCKED_QR = """
            SELECT req_key, user_id, scene, expires_at, status
            FROM dbo.wx_oa_bind_qr WITH (UPDLOCK, HOLDLOCK)
            """;

    @Query(value = LOCKED_QR + "WHERE req_key = :id", nativeQuery = true)
    Optional<WeChatOfficialAccountBindQr> findForUpdate(String id);

    @Query(value = LOCKED_QR + "WHERE scene = :scene", nativeQuery = true)
    Optional<WeChatOfficialAccountBindQr> findSceneForUpdate(String scene);

    Optional<WeChatOfficialAccountBindQr> findByScene(String scene);

    @Modifying
    @Query(value = "UPDATE dbo.wx_oa_bind_qr SET status = 'CANCELLED' WHERE req_key = :id AND status = 'PENDING'",
            nativeQuery = true)
    void cancelPending(String id);
}
