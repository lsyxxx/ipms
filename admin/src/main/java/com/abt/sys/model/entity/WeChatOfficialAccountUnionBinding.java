package com.abt.sys.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Nationalized;

import java.time.LocalDateTime;

/** Stores a verified service-account identity and a short-lived employee binding request. */
@Entity
@Table(name = "wx_oa_union_binding")
@Getter
@Setter
public class WeChatOfficialAccountUnionBinding {
    /** 服务号 AppID 与微信返回的 UnionID 组合键。 */
    @Id
    @Column(name = "identity_key", length = 193)
    private String id;

    /** 对应服务号 AppID。 */
    @Column(name = "app_id", nullable = false, length = 64)
    private String appId;

    /** 已通过关注事件核实的服务号 OpenID。 */
    @Column(name = "open_id", length = 128)
    private String openId;

    /** 发起绑定且已通过 OA 鉴权的员工账号。 */
    @Nationalized
    @Column(name = "user_id", length = 64)
    private String userId;

    /** 本次绑定授权的失效时间。空值表示没有待绑定请求。 */
    @Column(name = "expires_at")
    private LocalDateTime expiresAt;
}
