package com.abt.sys.model.dto;

/** 对员工公开的本人通知投递结果。 */
public record WeChatNotificationStatus(Long id, State state, Integer weChatErrorCode, String resultMessage) {
    /** 受理和最终送达分别由发送接口和微信回执确认。 */
    public enum State { PENDING, RETRY, SENDING, ACCEPTED, DELIVERED, FAILED, SKIPPED, UNKNOWN }
}
