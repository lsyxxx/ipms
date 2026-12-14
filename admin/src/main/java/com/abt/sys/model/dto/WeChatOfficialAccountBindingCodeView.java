package com.abt.sys.model.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDateTime;

/** 员工可发送到公众号会话的绑定码及有效期。 */
public record WeChatOfficialAccountBindingCodeView(String code,
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime expiresAt) {
}
