package com.abt.wf.controller;

import com.abt.common.model.R;
import com.abt.wf.model.WorkflowCopyModels.*;
import com.abt.wf.service.WorkflowCopyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 财务抄送配置、投递管理和当前用户收件箱。 */
@RestController
@RequestMapping("/wf/copy")
@RequiredArgsConstructor
public class WorkflowCopyController {
    private final WorkflowCopyService service;

    @GetMapping("/config/find-list")
    public R<List<ConfigView>> findConfigs() {
        return R.success(service.findConfigs());
    }

    @PostMapping("/config/save")
    public R<ConfigView> saveConfig(@Valid @RequestBody ConfigRequest request) {
        return R.success(service.saveConfig(request));
    }

    @GetMapping("/case/find-page")
    public R<Page<CaseView>> findCases(@RequestParam(required = false) String processInstanceId,
                                      @PageableDefault(sort = {"endTime", "processInstanceId"},
                                              direction = Sort.Direction.DESC) Pageable pageable) {
        return R.success(service.findCases(processInstanceId, pageable));
    }

    @GetMapping("/delivery/find-page")
    public R<Page<DeliveryView>> findDeliveries(@Valid @ModelAttribute DeliveryQuery filter,
                                                @PageableDefault(sort = {"sentTime", "id"},
                                                        direction = Sort.Direction.DESC) Pageable pageable) {
        return R.success(service.findDeliveries(filter, pageable));
    }

    @PostMapping("/delivery/retry/{id}")
    public R<Object> retryDelivery(@PathVariable Long id) {
        service.retryDelivery(id);
        return R.success("已安排抄送重发");
    }

    @GetMapping("/message/find-page")
    public R<Page<MessageView>> findMessages(@RequestParam(defaultValue = "false") boolean unreadOnly,
                                             @RequestParam(required = false) String processKey,
                                             @PageableDefault Pageable pageable) {
        return R.success(service.findMessages(unreadOnly, processKey, pageable));
    }

    @GetMapping("/message/find-by-ids")
    public R<List<MessageView>> findMessagesByIds(@RequestParam List<String> ids) {
        return R.success(service.findMessagesByIds(ids));
    }

    @GetMapping("/message/find-unread-count")
    public R<UnreadCountView> findUnreadCount() {
        return R.success(service.findUnreadCount());
    }

    @PostMapping("/message/read/{id}")
    public R<Void> readMessage(@PathVariable String id) {
        service.readMessage(id);
        return R.success();
    }
}
