package com.abt.sys.model.dto;

/** configured 表示已配置服务号 AppID，bound 表示当前员工已绑定该服务号。 */
public record WeChatOfficialAccountBindingStatus(boolean configured, boolean bound) {
}
