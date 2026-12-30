package com.abt.sys.model.dto;

/** 一次待办分配或站内抄送投递的微信通知事件。 */
public record WeChatNotificationEvent(Kind kind, String sourceId, String eventKey, String userId,
                                      String processKey, String processName, String taskName, String businessId) {
    /** 自测使用本人已有抄送的模板与数据。 */
    public enum Kind {
        TODO, TODO_CANDIDATE, COPY, TEST_COPY;

        public boolean isTodo() {
            return this == TODO || this == TODO_CANDIDATE;
        }
    }
}
