package com.abt.sys.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** 员工在已登录的 OA 会话中确认一次绑定。 */
public record WeChatOfficialAccountBindingConfirmRequest(
        @NotBlank(message = "请输入绑定码")
        @Pattern(regexp = "[0-9a-f]{32}", message = "绑定码格式错误") String code) {
}
