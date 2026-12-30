package com.abt.sys.service.impl;

import com.abt.common.util.TokenUtil;
import com.abt.sys.exception.BusinessException;
import com.abt.sys.model.dto.WeChatOfficialAccountBindingAdminModels.*;
import com.abt.sys.model.entity.TUser;
import com.abt.sys.model.entity.WeChatOfficialAccountBindQr;
import com.abt.sys.model.entity.WeChatOfficialAccountBinding;
import com.abt.sys.repository.EmployeeRepository;
import com.abt.sys.repository.TUserRepository;
import com.abt.sys.repository.WeChatOfficialAccountBindQrRepository;
import com.abt.sys.repository.WeChatOfficialAccountBindingRepository;
import com.abt.sys.repository.WeChatOfficialAccountUnionBindingRepository;
import com.abt.sys.service.WeChatOfficialAccountBindingAdminService;
import com.abt.sys.service.WeChatOfficialAccountMessageService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import static com.abt.sys.config.Constant.SYSTEM_ID;
import static com.abt.sys.model.entity.WeChatOfficialAccountBindQr.Status.*;

/** 在已有服务号绑定表上管理员工绑定。 */
@Service
@Slf4j
public class WeChatOfficialAccountBindingAdminServiceImpl implements WeChatOfficialAccountBindingAdminService {
    private static final int QR_LIFETIME_SECONDS = 600;
    private static final String SCENE_PREFIX = "abt_bind_";
    private static final Pattern SCENE_PATTERN = Pattern.compile(SCENE_PREFIX + "[a-f0-9]{32}");

    private final WeChatOfficialAccountBindingRepository bindings;
    private final WeChatOfficialAccountBindQrRepository codes;
    private final WeChatOfficialAccountUnionBindingRepository identities;
    private final TUserRepository users;
    private final EmployeeRepository employees;
    private final WeChatOfficialAccountMessageService weChat;
    private final String appId;

    public WeChatOfficialAccountBindingAdminServiceImpl(WeChatOfficialAccountBindingRepository bindings,
            WeChatOfficialAccountBindQrRepository codes, WeChatOfficialAccountUnionBindingRepository identities,
            TUserRepository users, EmployeeRepository employees, WeChatOfficialAccountMessageService weChat,
            @Value("${wechat.official-account.app-id:}") String appId) {
        this.bindings = bindings;
        this.codes = codes;
        this.identities = identities;
        this.users = users;
        this.employees = employees;
        this.weChat = weChat;
        this.appId = appId;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<BindingView> findPage(String keyword, Pageable pageable) {
        requireAdmin();
        String search = StringUtils.trimToNull(keyword);
        if (search != null) {
            search = "%" + search.replace("!", "!!").replace("%", "!%").replace("_", "!_").replace("[", "![") + "%";
        }
        return bindings.findAdminPage(appId, search, PageRequest.of(pageable.getPageNumber(),
                Math.min(100, pageable.getPageSize()), Sort.by(Sort.Direction.DESC, "boundTime", "id")))
                .map(row -> new BindingView(row.getId(), row.getAccount(), row.getName(), row.getOpenId(),
                        row.getFollowed(), row.getBoundTime()));
    }

    @Override
    @Transactional
    public BindingView save(Long id, SaveBinding request) {
        String operator = requireAdmin();
        TUser employee = requireEmployee(request.account());
        String openId = request.openId();
        if (!weChat.isVerifiedFollower(openId)) {
            throw new BusinessException("该 OpenID 无效或尚未关注当前服务号");
        }
        String userId = employee.getId();
        codes.findForUpdate(requestKey(userId));
        var binding = id == null ? new WeChatOfficialAccountBinding() : requireBinding(id);
        if (id == null && bindings.existsByAppIdAndUserId(appId, userId)) {
            throw new BusinessException("员工已有绑定，请使用编辑操作");
        }
        if (id != null && !userId.equals(binding.getUserId())) {
            throw new BusinessException("不能通过编辑变更绑定的员工账号");
        }
        var owner = bindings.findByAppIdAndOpenId(appId, openId);
        if (owner.isPresent() && !userId.equals(owner.get().getUserId())) {
            throw new BusinessException("此 OpenID 已绑定其他员工");
        }
        bindings.saveAndFlush(populate(binding, userId, openId));
        codes.cancelPending(requestKey(userId));
        identities.clearRequests(appId, userId);
        log.info("管理员保存公众号绑定，操作人ID={}，员工ID={}", operator, userId);
        return new BindingView(binding.getId(), employee.getAccount(), employee.getName(), binding.getOpenId(),
                binding.isFollowed(), binding.getBoundTime());
    }

    @Override
    @Transactional
    public void unbind(Long id) {
        String operator = requireAdmin();
        var binding = requireBinding(id);
        codes.cancelPending(requestKey(binding.getUserId()));
        identities.clearRequests(appId, binding.getUserId());
        bindings.delete(binding);
        log.info("管理员解除公众号绑定，操作人ID={}，员工ID={}", operator, binding.getUserId());
    }

    @Override
    @Transactional
    public QrView createQr(String account) {
        String operator = requireAdmin();
        TUser employee = requireEmployee(account);
        String userId = employee.getId();
        String key = requestKey(userId);
        var request = codes.findForUpdate(key).orElseGet(WeChatOfficialAccountBindQr::new);
        if (bindings.existsByAppIdAndUserId(appId, userId)) {
            throw new BusinessException("员工已有绑定，请先解除绑定");
        }
        String scene = SCENE_PREFIX + UUID.randomUUID().toString().replace("-", "");
        LocalDateTime expiresAt = LocalDateTime.now().plusSeconds(QR_LIFETIME_SECONDS);
        String imageUrl = weChat.createBindingQr(scene, QR_LIFETIME_SECONDS);
        request.setId(key);
        request.setUserId(userId);
        request.setScene(scene);
        request.setExpiresAt(expiresAt);
        request.setStatus(PENDING);
        codes.save(request);
        log.info("管理员生成公众号绑定二维码，操作人ID={}，员工ID={}", operator, userId);
        return new QrView(scene, imageUrl, expiresAt);
    }

    @Override
    @Transactional(readOnly = true)
    public QrStatus findQrStatus(String requestId) {
        requireAdmin();
        var request = codes.findByScene(requestId).orElse(null);
        if (request == null || !requestKey(request.getUserId()).equals(request.getId())) {
            return new QrStatus("EXPIRED");
        }
        if (request.getStatus() == PENDING && !request.getExpiresAt().isAfter(LocalDateTime.now())) {
            return new QrStatus("EXPIRED");
        }
        return new QrStatus(request.getStatus().name());
    }

    /** 仅由通过服务号验签的回调调用。扫码或关注事件已确认当前微信身份。 */
    @Override
    @Transactional
    public boolean acceptScan(String scene, String openId) {
        if (scene == null || !SCENE_PATTERN.matcher(scene).matches()) return false;
        var request = codes.findSceneForUpdate(scene).orElse(null);
        if (request == null || request.getStatus() != PENDING || !request.getExpiresAt().isAfter(LocalDateTime.now())) {
            return false;
        }
        String userId = request.getUserId();
        if (!requestKey(userId).equals(request.getId())) return false;
        if (employees.findActiveWorkflowCopyRecipients(List.of(userId)).isEmpty()
                || bindings.existsByAppIdAndUserId(appId, userId)
                || bindings.existsByAppIdAndOpenId(appId, openId)) {
            request.setStatus(CONFLICT);
            return false;
        }
        bindings.saveAndFlush(populate(new WeChatOfficialAccountBinding(), userId, openId));
        request.setStatus(BOUND);
        identities.clearRequests(appId, userId);
        log.info("已通过服务号二维码绑定员工，员工ID={}", userId);
        return true;
    }

    private WeChatOfficialAccountBinding populate(WeChatOfficialAccountBinding binding, String userId, String openId) {
        binding.setUserId(userId);
        binding.setAppId(appId);
        binding.setOpenId(openId);
        binding.setFollowed(true);
        binding.setBoundTime(LocalDateTime.now());
        return binding;
    }

    private WeChatOfficialAccountBinding requireBinding(Long id) {
        return bindings.findByIdAndAppId(id, appId)
                .orElseThrow(() -> new BusinessException("公众号绑定记录不存在"));
    }

    private TUser requireEmployee(String account) {
        return users.findByAccount(account.trim())
                .filter(user -> !employees.findActiveWorkflowCopyRecipients(List.of(user.getId())).isEmpty())
                .orElseThrow(() -> new BusinessException("没有找到在职且启用的员工账号"));
    }

    private String requestKey(String userId) {
        return appId + ":" + userId;
    }

    private String requireAdmin() {
        String operator = TokenUtil.getUseridFromAuthToken();
        if (!SYSTEM_ID.equals(operator)) throw new AccessDeniedException("仅系统管理员可管理公众号绑定");
        if (StringUtils.isBlank(appId)) throw new BusinessException("服务号尚未配置");
        return operator;
    }
}
