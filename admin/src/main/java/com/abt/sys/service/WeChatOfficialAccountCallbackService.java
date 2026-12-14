package com.abt.sys.service;

import com.abt.sys.model.dto.WeChatOfficialAccountCallbackQuery;

/** 微信服务号回调校验和绑定消息接收。 */
public interface WeChatOfficialAccountCallbackService {
    boolean verify(WeChatOfficialAccountCallbackQuery query);

    boolean receive(WeChatOfficialAccountCallbackQuery query, String body);
}
