package com.abt.sys.model.entity;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Nationalized;

import java.time.LocalDateTime;

/** 员工账号与指定微信服务号的绑定记录。 */
@Entity
@Table(name = "wx_oa_bind", uniqueConstraints = {
        @UniqueConstraint(name = "uq_wx_oa_binding_user", columnNames = {"app_id", "user_id"}),
        @UniqueConstraint(name = "uq_wx_oa_binding_openid", columnNames = {"app_id", "open_id"})
})
@JsonInclude(JsonInclude.Include.NON_EMPTY)
@Getter
@Setter
public class WeChatOfficialAccountBinding {
    /** 绑定记录主键。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** IPMS 内部员工的用户账号 ID。 */
    @Nationalized
    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    /** 员工绑定的微信服务号 AppID。 */
    @Column(name = "app_id", nullable = false, length = 64)
    private String appId;

    /** 员工微信账号在该服务号下的 OpenID。 */
    @Column(name = "open_id", nullable = false, length = 128)
    private String openId;

    /** 员工确认绑定的时间。 */
    @Column(name = "bound_time", nullable = false)
    private LocalDateTime boundTime;

    /** 员工是否仍关注服务号，取消关注时暂停售发。 */
    @Column(nullable = false)
    private boolean followed = true;
}
