package com.abt.sys.service.impl;

import com.abt.sys.model.dto.UserView;
import com.abt.sys.model.dto.WeChatOfficialAccountBindingStatus;
import com.abt.sys.model.entity.EmployeeInfo;
import com.abt.sys.repository.EmployeeRepository;
import com.abt.sys.repository.WeChatOfficialAccountBindQrRepository;
import com.abt.sys.repository.WeChatOfficialAccountBindingRepository;
import com.abt.sys.repository.WeChatOfficialAccountUnionBindingRepository;
import com.abt.sys.service.WeChatOfficialAccountMessageService;
import com.abt.sys.model.entity.WeChatOfficialAccountUnionBinding;
import com.abt.sys.model.entity.WeChatOfficialAccountBinding;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.abt.sys.model.dto.WeChatOfficialAccountBindingStatus.FollowStatus.*;

/** 验证绑定查询只读取当前内部员工在指定服务号下的状态。 */
class WeChatOfficialAccountBindingServiceImplTest {
    private final EmployeeRepository employees = mock(EmployeeRepository.class);
    private final WeChatOfficialAccountBindingRepository bindings = mock(WeChatOfficialAccountBindingRepository.class);
    private final WeChatOfficialAccountUnionBindingRepository identities =
            mock(WeChatOfficialAccountUnionBindingRepository.class);
    private final WeChatOfficialAccountMessageService weChat = mock(WeChatOfficialAccountMessageService.class);
    private final WeChatOfficialAccountBindQrRepository codes = mock(WeChatOfficialAccountBindQrRepository.class);
    private final WeChatOfficialAccountBindingServiceImpl service =
            new WeChatOfficialAccountBindingServiceImpl(employees, bindings, identities, weChat, codes, "wx-oa");

    @BeforeEach
    void signIn() {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new UserView().setId("employee-1"), "", List.of()));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void looksUpOnlyTheConfiguredAccountAndCurrentEmployee() {
        mockActiveEmployee();
        when(bindings.findFollowedByAppIdAndUserId("wx-oa", "employee-1"))
                .thenReturn(Optional.of(true), Optional.of(false), Optional.empty());

        assertEquals(new WeChatOfficialAccountBindingStatus(true, true, FOLLOWED), service.findStatus());
        assertEquals(new WeChatOfficialAccountBindingStatus(true, true, NOT_FOLLOWED), service.findStatus());
        assertEquals(new WeChatOfficialAccountBindingStatus(true, false, UNKNOWN), service.findStatus());
        verify(bindings, times(3)).findFollowedByAppIdAndUserId("wx-oa", "employee-1");
        verifyNoMoreInteractions(bindings);
    }

    @Test
    void reportsUnconfiguredAccountWithoutQueryingBindings() {
        mockActiveEmployee();
        var unconfigured = new WeChatOfficialAccountBindingServiceImpl(employees, bindings, identities, weChat, codes, "");

        assertEquals(new WeChatOfficialAccountBindingStatus(false, false, UNKNOWN), unconfigured.findStatus());
        verifyNoInteractions(bindings);
    }

    @Test
    void rejectsAccountsWithoutActiveEmployeeRecords() {
        assertThrows(AccessDeniedException.class, service::findStatus);
        verifyNoInteractions(bindings);
    }

    @Test
    void rejectsUnauthenticatedRequestsBeforeDatabaseAccess() {
        signOut();
        assertThrows(AuthenticationCredentialsNotFoundException.class, service::findStatus);
        verifyNoInteractions(employees, bindings);
    }

    @Test
    void unbindsOnlyTheCurrentEmployeeFromTheConfiguredAccount() {
        mockActiveEmployee();

        service.unbind();

        verify(bindings).deleteBinding("wx-oa", "employee-1");
        verifyNoMoreInteractions(bindings);
    }

    @Test
    void updatesFollowStatusForTheConfiguredAccountAndWeChatUser() {
        service.updateFollowStatus("openid-from-wechat", false);
        service.updateFollowStatus("openid-from-wechat", true);

        verify(bindings).updateFollowStatus("wx-oa", "openid-from-wechat", false);
        verify(bindings).updateFollowStatus("wx-oa", "openid-from-wechat", true);
        verifyNoMoreInteractions(bindings);
    }

    @Test
    void bindsThePendingEmployeeWhenTheirWechatFollows() {
        mockActiveEmployee();
        var identity = new WeChatOfficialAccountUnionBinding();
        identity.setId("wx-oa:union-1");
        identity.setAppId("wx-oa");
        when(identities.findForBinding(identity.getId())).thenReturn(Optional.of(identity));
        when(weChat.findMiniProgramUnionId("login-code")).thenReturn("union-1");
        when(weChat.findFollowerUnionId("oa-openid")).thenReturn("union-1");

        assertFalse(service.startBinding("login-code").bound());
        assertEquals("employee-1", identity.getUserId());
        verify(bindings, never()).saveAndFlush(any());

        service.updateFollowStatus("oa-openid", true);

        var saved = org.mockito.ArgumentCaptor.forClass(WeChatOfficialAccountBinding.class);
        verify(bindings).saveAndFlush(saved.capture());
        assertEquals("employee-1", saved.getValue().getUserId());
        assertEquals("oa-openid", saved.getValue().getOpenId());
        assertTrue(saved.getValue().isFollowed());
        assertNull(identity.getUserId());
    }

    @Test
    void repeatedFollowDoesNotReuseACompletedRequest() {
        mockActiveEmployee();
        var identity = new WeChatOfficialAccountUnionBinding();
        identity.setId("wx-oa:union-1");
        identity.setUserId("employee-1");
        identity.setExpiresAt(LocalDateTime.now().plusMinutes(2));
        when(identities.findForBinding(identity.getId())).thenReturn(Optional.of(identity));
        when(weChat.findFollowerUnionId("oa-openid")).thenReturn("union-1");

        service.updateFollowStatus("oa-openid", true);
        service.updateFollowStatus("oa-openid", true);

        verify(bindings, times(1)).saveAndFlush(any());
        assertNull(identity.getUserId());
    }

    @Test
    void expiredRequestCannotBindAnEmployee() {
        var identity = new WeChatOfficialAccountUnionBinding();
        identity.setId("wx-oa:union-1");
        identity.setUserId("employee-1");
        identity.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        when(identities.findForBinding(identity.getId())).thenReturn(Optional.of(identity));
        when(weChat.findFollowerUnionId("oa-openid")).thenReturn("union-1");

        service.updateFollowStatus("oa-openid", true);

        verify(bindings, never()).saveAndFlush(any());
    }

    private void mockActiveEmployee() {
        when(employees.findActiveWorkflowCopyRecipients(List.of("employee-1")))
                .thenReturn(List.of(new EmployeeInfo()));
    }
}
