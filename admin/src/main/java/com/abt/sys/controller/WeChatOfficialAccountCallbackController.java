package com.abt.sys.controller;

import com.abt.sys.model.dto.WeChatOfficialAccountCallbackQuery;
import com.abt.sys.service.WeChatOfficialAccountCallbackService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 微信服务器回调入口，返回微信约定的纯文本响应。 */
@RestController
@RequestMapping(value = "/public/wechat/official-account/callback", produces = MediaType.TEXT_PLAIN_VALUE)
@RequiredArgsConstructor
public class WeChatOfficialAccountCallbackController {
    private final WeChatOfficialAccountCallbackService service;

    @GetMapping
    public ResponseEntity<String> verify(@ModelAttribute WeChatOfficialAccountCallbackQuery query) {
        return service.verify(query) ? ResponseEntity.ok(query.echostr()) : ResponseEntity.status(403).build();
    }

    @PostMapping
    public ResponseEntity<String> receive(@ModelAttribute WeChatOfficialAccountCallbackQuery query, @RequestBody String body) {
        return service.receive(query, body) ? ResponseEntity.ok("success") : ResponseEntity.status(403).build();
    }
}
