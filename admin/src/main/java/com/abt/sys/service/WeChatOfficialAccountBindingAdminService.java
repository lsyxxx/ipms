package com.abt.sys.service;

import com.abt.sys.model.dto.WeChatOfficialAccountBindingAdminModels.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** 服务号绑定的管理员操作及扫码事件处理。 */
public interface WeChatOfficialAccountBindingAdminService {
    Page<BindingView> findPage(String keyword, Pageable pageable);

    BindingView save(Long id, SaveBinding request);

    void unbind(Long id);

    QrView createQr(String account);

    QrStatus findQrStatus(String requestId);

    boolean acceptScan(String scene, String openId);
}
