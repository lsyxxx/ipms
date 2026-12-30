package com.abt.sys.controller;

import com.abt.common.model.R;
import com.abt.sys.model.dto.WeChatOfficialAccountBindingAdminModels.*;
import com.abt.sys.service.WeChatOfficialAccountBindingAdminService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/** 公众号绑定管理页面的接口。 */
@RestController
@RequestMapping("/wechat/official-account/binding/admin")
@RequiredArgsConstructor
@Validated
public class WeChatOfficialAccountBindingAdminController {
    private final WeChatOfficialAccountBindingAdminService service;

    @GetMapping("/find-page")
    public R<Page<BindingView>> findPage(@RequestParam(required = false) @Size(max = 128) String keyword,
                                        @PageableDefault Pageable pageable) {
        return R.success(service.findPage(keyword, pageable));
    }

    @PostMapping("/save")
    public R<BindingView> create(@Valid @RequestBody SaveBinding request) {
        return R.success(service.save(null, request));
    }

    @PutMapping("/update/{id}")
    public R<BindingView> update(@PathVariable Long id, @Valid @RequestBody SaveBinding request) {
        return R.success(service.save(id, request));
    }

    @DeleteMapping("/delete/{id}")
    public R<Void> delete(@PathVariable Long id) {
        service.unbind(id);
        return R.success();
    }

    @PostMapping("/qr")
    public R<QrView> createQr(@Valid @RequestBody EmployeeAccount request) {
        return R.success(service.createQr(request.account()));
    }

    @GetMapping("/qr/find-status")
    public R<QrStatus> findQrStatus(@RequestParam @Size(max = 48) String requestId) {
        return R.success(service.findQrStatus(requestId));
    }
}
