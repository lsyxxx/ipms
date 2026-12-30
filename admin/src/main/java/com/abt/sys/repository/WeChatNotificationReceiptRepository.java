package com.abt.sys.repository;

import com.abt.sys.model.entity.WeChatNotificationReceipt;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/** 微信送达回执的数据访问。 */
public interface WeChatNotificationReceiptRepository extends JpaRepository<WeChatNotificationReceipt, Long> {
    Optional<WeChatNotificationReceipt> findByAppIdAndWeChatMessageId(String appId, String weChatMessageId);
}
