package com.abt.sys.service;

import com.abt.sys.model.dto.WeChatOfficialAccountBindingStatus;

/** 查询内部员工与当前微信服务号的绑定状态。 */
public interface WeChatOfficialAccountBindingService {
    WeChatOfficialAccountBindingStatus findStatus();

    WeChatOfficialAccountBindingStatus startBinding(String code);

    void unbind();

    void updateFollowStatus(String openId, boolean followed);
}
