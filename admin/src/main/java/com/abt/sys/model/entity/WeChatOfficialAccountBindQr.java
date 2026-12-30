package com.abt.sys.model.entity;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Nationalized;

import java.time.LocalDateTime;

/** 员工服务号扫码绑定的最新请求。 */
@Entity
@Table(name = "wx_oa_bind_qr")
@Getter
@Setter
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class WeChatOfficialAccountBindQr {
    /** 服务号 AppID 与员工 ID 的组合键。 */
    @Id
    @Nationalized
    @Column(name = "req_key", length = 129)
    private String id;
    /** 要绑定的内部员工 ID。 */
    @Nationalized
    @Column(name = "user_id", length = 64, nullable = false)
    private String userId;
    /** 微信二维码场景值。 */
    @Column(name = "scene", length = 48, nullable = false, unique = true)
    private String scene;
    /** 二维码失效时间。 */
    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;
    /** 等待、已绑定、冲突或取消。 */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 16, nullable = false)
    private Status status;

    public enum Status { PENDING, BOUND, CONFLICT, CANCELLED }
}
