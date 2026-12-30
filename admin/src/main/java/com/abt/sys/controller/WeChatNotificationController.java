package com.abt.sys.controller;

import com.abt.common.model.R;
import com.abt.sys.model.dto.WeChatNotificationStatus;
import com.abt.sys.service.WeChatNotificationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 员工自测与本人 OA 微信通知投递状态。 */
@RestController
@RequestMapping("/wechat/official-account/notification")
@RequiredArgsConstructor
public class WeChatNotificationController {
    private final WeChatNotificationService service;

    @PostMapping("/send-test")
    public R<WeChatNotificationStatus> sendTest(@Valid @RequestBody TestRequest request) {
        return R.success(service.sendTest(request.messageId()));
    }

    @GetMapping("/find-status/{id}")
    public R<WeChatNotificationStatus> findStatus(@PathVariable Long id) {
        return R.success(service.findStatus(id));
    }

    /** 仅可使用当前员工已收到的站内抄送消息发送自测。 */
    public record TestRequest(@NotBlank(message = "请输入本人的抄送消息 ID")
                              @Size(max = 64, message = "抄送消息 ID 最长 64 个字符") String messageId) {
    }
}
