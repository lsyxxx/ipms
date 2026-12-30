package com.abt.sys.service.impl;

import com.abt.common.util.TokenUtil;
import com.abt.sys.exception.BusinessException;
import com.abt.sys.model.dto.UserView;
import com.abt.sys.model.entity.WeChatOfficialAccountBinding;
import com.abt.sys.model.entity.WeChatOfficialAccountUnionBinding;
import com.abt.sys.model.dto.WeChatOfficialAccountBindingStatus;
import com.abt.sys.model.dto.WeChatOfficialAccountBindingStatus.FollowStatus;
import com.abt.sys.repository.EmployeeRepository;
import com.abt.sys.repository.WeChatOfficialAccountBindQrRepository;
import com.abt.sys.repository.WeChatOfficialAccountBindingRepository;
import com.abt.sys.repository.WeChatOfficialAccountUnionBindingRepository;
import com.abt.sys.service.WeChatOfficialAccountBindingService;
import com.abt.sys.service.WeChatOfficialAccountMessageService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.apache.commons.lang3.StringUtils.isBlank;

/** 管理内部员工服务号绑定与关注状态。 */
@Service
public class WeChatOfficialAccountBindingServiceImpl implements WeChatOfficialAccountBindingService {
    private static final int REQUEST_LIFETIME_MINUTES = 15;

    private final EmployeeRepository employees;
    private final WeChatOfficialAccountBindingRepository bindings;
    private final WeChatOfficialAccountUnionBindingRepository identities;
    private final WeChatOfficialAccountMessageService weChat;
    private final WeChatOfficialAccountBindQrRepository codes;
    private final String appId;

    public WeChatOfficialAccountBindingServiceImpl(EmployeeRepository employees,
            WeChatOfficialAccountBindingRepository bindings,
            WeChatOfficialAccountUnionBindingRepository identities,
            WeChatOfficialAccountMessageService weChat, WeChatOfficialAccountBindQrRepository codes,
            @Value("${wechat.official-account.app-id:}") String appId) {
        this.employees = employees;
        this.bindings = bindings;
        this.identities = identities;
        this.weChat = weChat;
        this.codes = codes;
        this.appId = appId;
    }

    @Override
    @Transactional(readOnly = true)
    public WeChatOfficialAccountBindingStatus findStatus() {
        return statusFor(currentEmployeeId());
    }

    private WeChatOfficialAccountBindingStatus statusFor(String userId) {
        if (isBlank(appId)) {
            return new WeChatOfficialAccountBindingStatus(false, false, FollowStatus.UNKNOWN);
        }
        return bindings.findFollowedByAppIdAndUserId(appId, userId)
                .map(followed -> new WeChatOfficialAccountBindingStatus(true, true,
                        followed ? FollowStatus.FOLLOWED : FollowStatus.NOT_FOLLOWED))
                .orElseGet(() -> new WeChatOfficialAccountBindingStatus(true, false, FollowStatus.UNKNOWN));
    }

    @Override
    @Transactional
    public WeChatOfficialAccountBindingStatus startBinding(String code) {
        String userId = currentEmployeeId();
        var current = statusFor(userId);
        if (!current.configured()) {
            throw new BusinessException("公众号提醒尚未配置");
        }
        if (current.bound()) {
            return current;
        }

        var identity = lockIdentity(weChat.findMiniProgramUnionId(code));
        LocalDateTime now = LocalDateTime.now();
        if (isPending(identity, now) && !userId.equals(identity.getUserId())) {
            throw new BusinessException("当前微信已有其他员工的绑定请求，请稍后重试");
        }
        identity.setUserId(userId);
        identity.setExpiresAt(now.plusMinutes(REQUEST_LIFETIME_MINUTES));
        if (!isBlank(identity.getOpenId())) {
            if (bindings.existsByAppIdAndOpenId(appId, identity.getOpenId())) {
                throw new BusinessException("此微信已绑定员工账号，请先解除原绑定");
            }
            completeBinding(identity, now);
        }
        identities.save(identity);
        return statusFor(userId);
    }

    @Override
    @Transactional
    public void unbind() {
        String userId = currentEmployeeId();
        codes.cancelPending(appId + ":" + userId);
        identities.clearRequests(appId, userId);
        bindings.deleteBinding(appId, userId);
    }

    @Override
    @Transactional
    public void updateFollowStatus(String openId, boolean followed) {
        if (!followed) {
            identities.clearFollower(appId, openId);
        } else {
            String unionId = weChat.findFollowerUnionId(openId);
            if (!isBlank(unionId)) {
                var identity = lockIdentity(unionId);
                identity.setOpenId(openId);
                LocalDateTime now = LocalDateTime.now();
                if (isPending(identity, now)) {
                    completeBinding(identity, now);
                }
                identities.save(identity);
            }
        }
        bindings.updateFollowStatus(appId, openId, followed);
    }

    private WeChatOfficialAccountUnionBinding lockIdentity(String unionId) {
        if (isBlank(unionId) || !unionId.matches("[A-Za-z0-9_-]{1,128}")) {
            throw new BusinessException("微信未返回有效的统一身份");
        }
        String key = appId + ":" + unionId;
        return identities.findForBinding(key).orElseGet(() -> {
            var identity = new WeChatOfficialAccountUnionBinding();
            identity.setId(key);
            identity.setAppId(appId);
            return identity;
        });
    }

    private boolean isPending(WeChatOfficialAccountUnionBinding identity, LocalDateTime now) {
        return identity.getUserId() != null && identity.getExpiresAt() != null
                && identity.getExpiresAt().isAfter(now);
    }

    private void completeBinding(WeChatOfficialAccountUnionBinding identity, LocalDateTime now) {
        String userId = identity.getUserId();
        if (!employees.findActiveWorkflowCopyRecipients(List.of(userId)).isEmpty()
                && !bindings.existsByAppIdAndUserId(appId, userId)
                && !bindings.existsByAppIdAndOpenId(appId, identity.getOpenId())) {
            var binding = new WeChatOfficialAccountBinding();
            binding.setUserId(userId);
            binding.setAppId(appId);
            binding.setOpenId(identity.getOpenId());
            binding.setBoundTime(now);
            bindings.saveAndFlush(binding);
        }
        identity.setUserId(null);
        identity.setExpiresAt(null);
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
