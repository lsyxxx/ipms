package com.abt.sys.model.entity;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Nationalized;

import java.time.LocalDateTime;

/** 员工发起并由公众号消息核验的一次性绑定请求。 */
@Entity
@Table(name = "wx_oa_code")
@JsonInclude(JsonInclude.Include.NON_EMPTY)
@Getter
@Setter
public class WeChatOfficialAccountBindingCode {
    /** 随机生成的一次性绑定码。 */
    @Id
    @Column(name = "code", length = 32)
    private String code;

    /** 发起绑定的内部员工账号 ID。 */
    @Nationalized
    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    /** 本次绑定对应的服务号 AppID。 */
    @Column(name = "app_id", nullable = false, length = 64)
    private String appId;

    /** 已从签名验证通过的公众号消息中取得的发送者 OpenID。 */
    @Column(name = "open_id", length = 128)
    private String openId;

    /** 绑定码截止时间。 */
    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;
}
