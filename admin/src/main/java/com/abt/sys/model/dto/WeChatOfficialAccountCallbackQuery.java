package com.abt.sys.model.dto;

/** 微信服务号服务器校验和安全模式回调的查询参数。 */
public record WeChatOfficialAccountCallbackQuery(String signature, String timestamp, String nonce,
                                                  String echostr, String msg_signature) {
}
