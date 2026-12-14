package com.abt.sys.service.impl;

import com.abt.common.util.TokenUtil;
import com.abt.sys.exception.BusinessException;
import com.abt.sys.model.dto.UserView;
import com.abt.sys.model.dto.WeChatOfficialAccountBindingCodeView;
import com.abt.sys.model.dto.WeChatOfficialAccountBindingStatus;
import com.abt.sys.model.entity.WeChatOfficialAccountBinding;
import com.abt.sys.model.entity.WeChatOfficialAccountBindingCode;
import com.abt.sys.repository.EmployeeRepository;
import com.abt.sys.repository.WeChatOfficialAccountBindingCodeRepository;
import com.abt.sys.repository.WeChatOfficialAccountBindingRepository;
import com.abt.sys.service.WeChatOfficialAccountBindingService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.apache.commons.lang3.StringUtils.isBlank;

/** 核验内部员工和公众号消息发送者，并确认绑定关系。 */
@Service
public class WeChatOfficialAccountBindingServiceImpl implements WeChatOfficialAccountBindingService {
    private static final int CODE_VALID_MINUTES = 5;

    private final EmployeeRepository employees;
    private final WeChatOfficialAccountBindingRepository bindings;
    private final WeChatOfficialAccountBindingCodeRepository codes;
    private final String appId;

    public WeChatOfficialAccountBindingServiceImpl(EmployeeRepository employees,
            WeChatOfficialAccountBindingRepository bindings, WeChatOfficialAccountBindingCodeRepository codes,
            @Value("${wechat.official-account.app-id:}") String appId) {
        this.employees = employees;
        this.bindings = bindings;
        this.codes = codes;
        this.appId = appId;
    }

    @Override
    @Transactional(readOnly = true)
    public WeChatOfficialAccountBindingStatus findStatus() {
        String userId = currentEmployeeId();
        boolean configured = !isBlank(appId);
        return new WeChatOfficialAccountBindingStatus(configured,
                configured && bindings.existsByAppIdAndUserId(appId, userId));
    }

    @Override
    @Transactional
    public WeChatOfficialAccountBindingCodeView createCode() {
        String userId = currentEmployeeId();
        if (isBlank(appId)) {
            throw new BusinessException("尚未配置微信服务号 AppID");
        }
        if (bindings.existsByAppIdAndUserId(appId, userId)) {
            throw new BusinessException("当前员工已绑定该公众号");
        }

        LocalDateTime now = LocalDateTime.now();
        codes.deleteExpired(now);
        WeChatOfficialAccountBindingCode request = new WeChatOfficialAccountBindingCode();
        request.setCode(UUID.randomUUID().toString().replace("-", ""));
        request.setUserId(userId);
        request.setAppId(appId);
        request.setExpiresAt(now.plusMinutes(CODE_VALID_MINUTES));
        codes.save(request);
        return new WeChatOfficialAccountBindingCodeView(request.getCode(), request.getExpiresAt());
    }

    @Override
    @Transactional
    public WeChatOfficialAccountBindingStatus confirm(String code) {
        String userId = currentEmployeeId();
        WeChatOfficialAccountBindingCode request = codes.findForUpdate(code, appId)
                .filter(item -> userId.equals(item.getUserId()) && item.getExpiresAt().isAfter(LocalDateTime.now()))
                .orElseThrow(() -> new BusinessException("绑定码无效或已过期，请重新获取"));
        if (request.getOpenId() == null) {
            throw new BusinessException("尚未收到公众号绑定消息，请发送绑定码后再确认");
        }
        if (bindings.existsByAppIdAndUserId(appId, userId)
                || bindings.existsByAppIdAndOpenId(appId, request.getOpenId())) {
            throw new BusinessException("当前员工或微信账号已有公众号绑定");
        }
        WeChatOfficialAccountBinding binding = new WeChatOfficialAccountBinding();
        binding.setUserId(userId);
        binding.setAppId(appId);
        binding.setOpenId(request.getOpenId());
        binding.setBoundTime(LocalDateTime.now());
        try {
            bindings.saveAndFlush(binding);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException("当前员工或微信账号已有公众号绑定");
        }
        codes.delete(request);
        return new WeChatOfficialAccountBindingStatus(true, true);
    }

    @Override
    @Transactional
    public void recordVerifiedSender(String code, String openId) {
        codes.findForUpdate(code, appId)
                .filter(item -> item.getOpenId() == null && item.getExpiresAt().isAfter(LocalDateTime.now()))
                .ifPresent(item -> item.setOpenId(openId));
    }

    @Override
    @Transactional
    public void unbind() {
        String userId = currentEmployeeId();
        codes.deleteForUser(appId, userId);
        bindings.deleteBinding(appId, userId);
    }

    @Override
    @Transactional
    public void updateFollowStatus(String openId, boolean followed) {
        if (!followed) {
            codes.clearVerifiedSender(appId, openId);
        }
        bindings.updateFollowStatus(appId, openId, followed);
    }

    private String currentEmployeeId() {
        Authentication auth = TokenUtil.getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof UserView user)
                || isBlank(user.getId())) {
            throw new AuthenticationCredentialsNotFoundException("请先登录系统");
        }
        if (employees.findActiveWorkflowCopyRecipients(List.of(user.getId())).isEmpty()) {
            throw new AccessDeniedException("仅在职且账号启用的内部员工可使用公众号绑定");
        }
        return user.getId();
    }
}
