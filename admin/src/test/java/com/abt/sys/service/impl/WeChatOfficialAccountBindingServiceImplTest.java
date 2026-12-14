package com.abt.sys.service.impl;

import com.abt.sys.exception.BusinessException;
import com.abt.sys.model.dto.UserView;
import com.abt.sys.model.dto.WeChatOfficialAccountBindingStatus;
import com.abt.sys.model.entity.EmployeeInfo;
import com.abt.sys.model.entity.WeChatOfficialAccountBindingCode;
import com.abt.sys.repository.EmployeeRepository;
import com.abt.sys.repository.WeChatOfficialAccountBindingCodeRepository;
import com.abt.sys.repository.WeChatOfficialAccountBindingRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 验证绑定查询只读取当前内部员工在指定服务号下的状态。 */
class WeChatOfficialAccountBindingServiceImplTest {
    private final EmployeeRepository employees = mock(EmployeeRepository.class);
    private final WeChatOfficialAccountBindingRepository bindings = mock(WeChatOfficialAccountBindingRepository.class);
    private final WeChatOfficialAccountBindingCodeRepository codes = mock(WeChatOfficialAccountBindingCodeRepository.class);
    private final WeChatOfficialAccountBindingServiceImpl service =
            new WeChatOfficialAccountBindingServiceImpl(employees, bindings, codes, "wx-oa");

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
        when(bindings.existsByAppIdAndUserId("wx-oa", "employee-1")).thenReturn(true, false);

        assertEquals(new WeChatOfficialAccountBindingStatus(true, true), service.findStatus());
        assertEquals(new WeChatOfficialAccountBindingStatus(true, false), service.findStatus());
        verify(bindings, times(2)).existsByAppIdAndUserId("wx-oa", "employee-1");
        verifyNoMoreInteractions(bindings);
    }

    @Test
    void reportsUnconfiguredAccountWithoutQueryingBindings() {
        mockActiveEmployee();
        var unconfigured = new WeChatOfficialAccountBindingServiceImpl(employees, bindings, codes, "");

        assertEquals(new WeChatOfficialAccountBindingStatus(false, false), unconfigured.findStatus());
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
    void bindsOnlyAfterVerifiedCallbackAndEmployeeConfirmation() {
        mockActiveEmployee();
        var view = service.createCode();
        var captured = ArgumentCaptor.forClass(WeChatOfficialAccountBindingCode.class);
        verify(codes).save(captured.capture());
        var request = captured.getValue();
        assertEquals("employee-1", request.getUserId());
        assertEquals(view.code(), request.getCode());
        when(codes.findForUpdate(request.getCode(), "wx-oa")).thenReturn(Optional.of(request));

        assertThrows(BusinessException.class, () -> service.confirm(view.code()));
        service.recordVerifiedSender(view.code(), "openid-from-wechat");
        service.recordVerifiedSender(view.code(), "different-openid");
        verify(bindings, never()).saveAndFlush(any());

        assertEquals(new WeChatOfficialAccountBindingStatus(true, true), service.confirm(view.code()));
        verify(bindings).saveAndFlush(argThat(binding -> binding.getUserId().equals("employee-1")
                && binding.getAppId().equals("wx-oa") && binding.getOpenId().equals("openid-from-wechat")));
        verify(codes).delete(request);
    }

    @Test
    void cannotConfirmSomeoneElsesBindingCodeOrUseAnExpiredCode() {
        mockActiveEmployee();
        var request = new WeChatOfficialAccountBindingCode();
        request.setExpiresAt(LocalDateTime.now().plusMinutes(2));
        request.setUserId("employee-2");
        request.setOpenId("openid-from-wechat");
        when(codes.findForUpdate("code", "wx-oa")).thenReturn(Optional.of(request));

        assertThrows(BusinessException.class, () -> service.confirm("code"));
        request.setUserId("employee-1");
        request.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        assertThrows(BusinessException.class, () -> service.confirm("code"));
        verifyNoInteractions(bindings);
    }

    private void mockActiveEmployee() {
        when(employees.findActiveWorkflowCopyRecipients(List.of("employee-1")))
                .thenReturn(List.of(new EmployeeInfo()));
    }
}
