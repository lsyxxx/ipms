package com.abt.sys.service.impl;

import com.abt.common.util.TokenUtil;
import com.abt.sys.exception.BusinessException;
import com.abt.sys.model.dto.WeChatOfficialAccountBindingAdminModels.SaveBinding;
import com.abt.sys.model.entity.EmployeeInfo;
import com.abt.sys.model.entity.TUser;
import com.abt.sys.model.entity.WeChatOfficialAccountBindQr;
import com.abt.sys.model.entity.WeChatOfficialAccountBinding;
import com.abt.sys.repository.*;
import com.abt.sys.service.WeChatOfficialAccountMessageService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.abt.sys.config.Constant.SYSTEM_ID;
import static com.abt.sys.model.entity.WeChatOfficialAccountBindQr.Status.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WeChatOfficialAccountBindingAdminServiceImplTest {
    private static final String SCENE = "abt_bind_0123456789abcdef0123456789abcdef";
    private final WeChatOfficialAccountBindingRepository bindings = mock(WeChatOfficialAccountBindingRepository.class);
    private final WeChatOfficialAccountBindQrRepository codes = mock(WeChatOfficialAccountBindQrRepository.class);
    private final TUserRepository users = mock(TUserRepository.class);
    private final EmployeeRepository employees = mock(EmployeeRepository.class);
    private final WeChatOfficialAccountMessageService weChat = mock(WeChatOfficialAccountMessageService.class);
    private final WeChatOfficialAccountBindingAdminServiceImpl service = new WeChatOfficialAccountBindingAdminServiceImpl(
            bindings, codes, mock(WeChatOfficialAccountUnionBindingRepository.class), users, employees, weChat, "wx-oa");

    @Test
    void rejectsRegularEmployeesBeforeReadingBindings() {
        try (var token = mockStatic(TokenUtil.class)) {
            token.when(TokenUtil::getUseridFromAuthToken).thenReturn("employee");
            assertThrows(AccessDeniedException.class, () -> service.findPage(null, PageRequest.of(0, 20)));
        }
        verifyNoInteractions(bindings);
    }

    @Test
    void rejectsUnverifiedOpenIdWithoutWritingBindings() {
        var employee = new TUser();
        employee.setId("employee");
        when(users.findByAccount("abt112")).thenReturn(Optional.of(employee));
        when(employees.findActiveWorkflowCopyRecipients(List.of("employee"))).thenReturn(List.of(new EmployeeInfo()));
        try (var token = mockStatic(TokenUtil.class)) {
            token.when(TokenUtil::getUseridFromAuthToken).thenReturn(SYSTEM_ID);
            assertThrows(BusinessException.class, () -> service.save(null, new SaveBinding("abt112", "oa-openid")));
        }
        verify(weChat).isVerifiedFollower("oa-openid");
        verifyNoInteractions(bindings);
    }

    @Test
    void bindsOnceOnVerifiedScanAndDoesNotAcceptReplay() {
        var request = requestWithExpiry(LocalDateTime.now().plusMinutes(2));
        when(codes.findSceneForUpdate(SCENE)).thenReturn(Optional.of(request));
        when(employees.findActiveWorkflowCopyRecipients(List.of("employee"))).thenReturn(List.of(new EmployeeInfo()));

        assertTrue(service.acceptScan(SCENE, "oa-openid"));
        assertFalse(service.acceptScan(SCENE, "oa-openid"));

        var saved = ArgumentCaptor.forClass(WeChatOfficialAccountBinding.class);
        verify(bindings).saveAndFlush(saved.capture());
        assertEquals("employee", saved.getValue().getUserId());
        assertEquals("oa-openid", saved.getValue().getOpenId());
        assertTrue(saved.getValue().isFollowed());
        assertEquals(BOUND, request.getStatus());
    }

    @Test
    void rejectsExpiredQrAndDoesNotOverwriteAnotherEmployee() {
        when(codes.findSceneForUpdate(SCENE)).thenReturn(Optional.of(requestWithExpiry(LocalDateTime.now().minusSeconds(1))));
        assertFalse(service.acceptScan(SCENE, "oa-openid"));

        var request = requestWithExpiry(LocalDateTime.now().plusMinutes(2));
        when(codes.findSceneForUpdate(SCENE)).thenReturn(Optional.of(request));
        when(employees.findActiveWorkflowCopyRecipients(List.of("employee"))).thenReturn(List.of(new EmployeeInfo()));
        when(bindings.existsByAppIdAndOpenId("wx-oa", "oa-openid")).thenReturn(true);

        assertFalse(service.acceptScan(SCENE, "oa-openid"));
        assertEquals(CONFLICT, request.getStatus());
        verify(bindings, never()).saveAndFlush(any());
    }

    private WeChatOfficialAccountBindQr requestWithExpiry(LocalDateTime expiresAt) {
        var request = new WeChatOfficialAccountBindQr();
        request.setUserId("employee");
        request.setId("wx-oa:employee");
        request.setScene(SCENE);
        request.setExpiresAt(expiresAt);
        request.setStatus(PENDING);
        return request;
    }
}
