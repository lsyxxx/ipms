package com.abt.sys.model.entity;

import com.abt.sys.model.dto.WeChatNotificationEvent.Kind;
import com.abt.sys.model.dto.WeChatNotificationStatus.State;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Nationalized;

import java.time.LocalDateTime;

/** IPMS 到微信服务号的持久化通知和发送状态。 */
@Entity
@Table(name = "wx_oa_msg")
@JsonInclude(JsonInclude.Include.NON_EMPTY)
@Getter
@Setter
public class WeChatNotification {
    /** 通知发送记录主键。 */
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    /** 本条通知使用的服务号 AppID。 */
    @Column(name = "app_id", nullable = false, length = 64)
    private String appId;
    /** 业务事件编号，待办包含任务版本，抄送使用消息编号。 */
    @Column(name = "event_key", nullable = false, length = 160)
    private String eventKey;
    /** 接收人的内部账号 ID。 */
    @Nationalized @Column(name = "user_id", nullable = false, length = 64)
    private String userId;
    /** 通知来源类型，待办、抄送或个人自测。 */
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16)
    private Kind kind;
    /** Camunda 任务 ID 或站内抄送消息 ID。 */
    @Column(name = "source_id", nullable = false, length = 64)
    private String sourceId;
    /** 流程定义 Key，用于选择小程序详情入口。 */
    @Column(name = "process_key", length = 64)
    private String processKey;
    /** 流程名称。 */
    @Nationalized @Column(name = "process_name", length = 100)
    private String processName;
    /** 待办节点名称。 */
    @Nationalized @Column(name = "task_name", length = 100)
    private String taskName;
    /** 可选的单据 ID。 */
    @Nationalized @Column(name = "business_id", length = 64)
    private String businessId;
    /** 事件登记时间。 */
    @Column(name = "create_time", nullable = false)
    private LocalDateTime createTime;
    /** 下次允许发送的时间。 */
    @Column(name = "next_attempt_time", nullable = false)
    private LocalDateTime nextAttemptTime;
    /** 最近一次状态变化时间。 */
    @Column(name = "update_time", nullable = false)
    private LocalDateTime updateTime;
    /** 已尝试发送次数。 */
    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;
    /** 发送处理状态。 */
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16)
    private State state;
    /** 微信受理后的消息 ID。 */
    @Column(name = "wechat_message_id", length = 64)
    private String weChatMessageId;
    /** 微信接口返回的错误码。 */
    @Column(name = "wechat_error_code")
    private Integer weChatErrorCode;
    /** 发送失败或跳过的原因。 */
    @Nationalized @Column(name = "result_message", length = 160)
    private String resultMessage;
}
