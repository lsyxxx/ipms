package com.abt.sys.service;

import com.abt.sys.model.dto.WeChatOfficialAccountBindingStatus;
import com.abt.sys.model.dto.WeChatOfficialAccountBindingCodeView;

/** 查询内部员工与当前微信服务号的绑定状态。 */
public interface WeChatOfficialAccountBindingService {
    WeChatOfficialAccountBindingStatus findStatus();

    WeChatOfficialAccountBindingCodeView createCode();

    WeChatOfficialAccountBindingStatus confirm(String code);

    void recordVerifiedSender(String code, String openId);

    void unbind();

    void updateFollowStatus(String openId, boolean followed);
}
