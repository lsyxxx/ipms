package com.abt.sys.service;

import java.util.Map;

/** 微信服务号模板消息的公共发送接口。 */
public interface WeChatOfficialAccountMessageService {

    /** 使用小程序登录凭证读取经微信核实的 UnionID。 */
    String findMiniProgramUnionId(String code);

    /** 获取已关注者的 UnionID，资料不含 UnionID 时返回空值。 */
    String findFollowerUnionId(String openId);

    /** 核实服务号 OpenID 存在且目前仍关注。 */
    boolean isVerifiedFollower(String openId);

    /** 生成带指定场景值的临时服务号二维码，返回图片地址。 */
    String createBindingQr(String scene, int expiresIn);

    /** 按已开通的服务号模板发送一条消息，使用服务号下的收件人 OpenID。 */
    SendResult sendTemplateMessage(TemplateMessage message);

    /** 模板字段值由调用方按微信公众平台配置提供。 */
    record TemplateMessage(String openId, String templateId, Map<String, String> data, MiniProgram miniProgram) {
    }

    /** 关联小程序及其已发布的目标页面，允许为空。 */
    record MiniProgram(String appId, String pagePath) {
    }

    /** 微信受理后返回消息 ID，受理状态与最终送达状态分别确认。 */
    record SendResult(SendStatus status, String messageId, Integer weChatErrorCode, String message) {
    }

    /** 发送结果用于上层决定是否安全重试。 */
    enum SendStatus {
        ACCEPTED,
        NOT_SENT,
        REJECTED,
        UNKNOWN
    }
}
