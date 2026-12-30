package com.abt.sys.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/** 公众号绑定管理的接口模型。 */
public final class WeChatOfficialAccountBindingAdminModels {
    private WeChatOfficialAccountBindingAdminModels() {
    }

    public record BindingView(Long id, String account, String name, String openId, boolean followed,
                              LocalDateTime boundTime) {
    }

    public record SaveBinding(@NotBlank(message = "请输入员工账号")
                              @Size(max = 64) String account,
                              @NotBlank(message = "请输入服务号 OpenID")
                              @Pattern(regexp = "[A-Za-z0-9_-]{1,128}", message = "服务号 OpenID 格式无效")
                              String openId) {
    }

    public record EmployeeAccount(@NotBlank(message = "请输入员工账号") @Size(max = 64) String account) {
    }

    public record QrView(String requestId, String imageUrl, LocalDateTime expiresAt) {
    }

    public record QrStatus(String status) {
    }
}
