package com.abt.sys.model.entity;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 微信异步送达结果，可先于发送接口响应落库。 */
@Entity
@Table(name = "wx_oa_receipt")
@JsonInclude(JsonInclude.Include.NON_EMPTY)
@Getter
@Setter
public class WeChatNotificationReceipt {
    /** 回执记录主键。 */
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    /** 服务号 AppID。 */
    @Column(name = "app_id", nullable = false, length = 64)
    private String appId;
    /** 微信分配的消息 ID。 */
    @Column(name = "wechat_message_id", nullable = false, length = 64)
    private String weChatMessageId;
    /** 微信是否确认送达。 */
    @Column(nullable = false)
    private boolean delivered;
    /** 回执接收时间。 */
    @Column(name = "create_time", nullable = false)
    private LocalDateTime createTime;
}
