package com.abt.sys.model.dto;

/** 当前员工的服务号配置、绑定及最近一次可确认的关注状态。 */
public record WeChatOfficialAccountBindingStatus(boolean configured, boolean bound, FollowStatus followStatus) {
    public enum FollowStatus {
        FOLLOWED, NOT_FOLLOWED, UNKNOWN
    }
}
