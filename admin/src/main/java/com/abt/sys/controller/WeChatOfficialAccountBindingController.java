package com.abt.sys.controller;

import com.abt.common.model.R;
import com.abt.sys.model.dto.WeChatOfficialAccountBindingCodeView;
import com.abt.sys.model.dto.WeChatOfficialAccountBindingConfirmRequest;
import com.abt.sys.model.dto.WeChatOfficialAccountBindingStatus;
import com.abt.sys.service.WeChatOfficialAccountBindingService;
import lombok.RequiredArgsConstructor;
import jakarta.validation.Valid;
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

    @PostMapping("/create-code")
    public R<WeChatOfficialAccountBindingCodeView> createCode() {
        return R.success(service.createCode());
    }

    @PostMapping("/confirm")
    public R<WeChatOfficialAccountBindingStatus> confirm(@Valid @RequestBody WeChatOfficialAccountBindingConfirmRequest request) {
        return R.success(service.confirm(request.code()));
    }

    @PostMapping("/unbind")
    public R<Void> unbind() {
        service.unbind();
        return R.success();
    }
}
