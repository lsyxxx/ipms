package com.abt.sys.controller;

import com.abt.common.model.R;
import com.abt.sys.model.dto.WeChatOfficialAccountBindingStatus;
import com.abt.sys.service.WeChatOfficialAccountBindingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 当前员工的微信服务号绑定及状态查询。 */
@RestController
@RequestMapping("/wechat/official-account/binding")
@RequiredArgsConstructor
public class WeChatOfficialAccountBindingController {
    private final WeChatOfficialAccountBindingService service;

    @GetMapping("/find-status")
    public R<WeChatOfficialAccountBindingStatus> findStatus() {
        return R.success(service.findStatus());
    }

    @PostMapping("/start")
    public R<WeChatOfficialAccountBindingStatus> start(@Valid @RequestBody StartRequest request) {
        return R.success(service.startBinding(request.code()));
    }

    public record StartRequest(@NotBlank(message = "缺少微信登录凭证")
                               @Size(max = 128, message = "微信登录凭证无效") String code) {
    }

    @PostMapping("/unbind")
    public R<Void> unbind() {
        service.unbind();
        return R.success();
    }
}
