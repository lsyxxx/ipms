package com.abt.sys.service;

import com.abt.sys.model.dto.WeChatNotificationEvent;
import com.abt.sys.model.dto.WeChatNotificationStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** 登记、分发及查询 OA 微信通知。 */
public interface WeChatNotificationService {
    void enqueue(WeChatNotificationEvent event);
    WeChatNotificationStatus sendTest(String messageId);
    WeChatNotificationStatus findStatus(Long id);
    List<Long> findDue();
    Optional<Delivery> claim(Long id);
    void finish(Long id, WeChatOfficialAccountMessageService.SendResult result);
    void skip(Long id, String reason);
    void recordReceipt(String messageId, boolean delivered);
    void reconcile();

    /** 抢占成功后交给后台线程的发送所需字段。 */
    record Delivery(Long id, String openId, WeChatNotificationEvent event, LocalDateTime createTime,
                    String workflowSummary) {
    }
}
