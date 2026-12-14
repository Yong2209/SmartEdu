package com.smartedu;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.smartedu.common.security.SessionAuthenticationFilter;
import com.smartedu.modules.authentication.dto.request.LoginRequest;
import com.smartedu.modules.authentication.entity.UserSession;
import com.smartedu.modules.authentication.repository.UserSessionRepository;
import com.smartedu.modules.authentication.service.AuthenticationService;
import com.smartedu.modules.user_management.entity.User;
import com.smartedu.modules.user_management.entity.Role;
import com.smartedu.modules.user_management.repository.UserRepository;

class SessionLifetimeTest {
    @ParameterizedTest
    @CsvSource({"STUDENT,false,24","STUDENT,true,720","ADMIN,true,2","ADMIN,false,2"})
    void loginAndRenew(String role, boolean remember, int hours) throws Exception {
        UserRepository users = mock(UserRepository.class);
        UserSessionRepository sessions = mock(UserSessionRepository.class);
        PasswordEncoder passwords = mock(PasswordEncoder.class);
        User user = mock(User.class);
        Role assigned = mock(Role.class);
        when(assigned.getCode()).thenReturn(role);
        when(user.getRole()).thenReturn(assigned);
        when(user.getUsername()).thenReturn("test");
        when(user.getAccountStatus()).thenReturn("ACTIVE");
        when(user.getEmailVerifiedAt()).thenReturn(LocalDateTime.now());
        when(users.findByEmail("test")).thenReturn(Optional.of(user));
        when(passwords.matches("test", null)).thenReturn(true);
        new AuthenticationService(users,sessions,passwords,86400000L)
                .login(new LoginRequest("test","test",remember));
        var capture = ArgumentCaptor.forClass(UserSession.class);
        verify(sessions).save(capture.capture());
        UserSession session = capture.getValue();
        assertEquals(Duration.ofHours(hours),Duration.between(session.getLastActivityAt(),session.getExpiresAt()));
        session.setId(1L);
        session.setLastActivityAt(session.getLastActivityAt().minusMinutes(10));
        session.setExpiresAt(session.getExpiresAt().minusMinutes(10));
        when(sessions.findByTokenHash(anyString())).thenReturn(Optional.of(session));
        when(sessions.extend(eq(1L),any(),any())).thenReturn(1);
        assertTrue(call(sessions,"/api/profile"));
        verify(sessions,never()).extend(anyLong(),any(),any());
        assertTrue(call(sessions,"/api/auth/keep-alive"));
        var now = ArgumentCaptor.forClass(LocalDateTime.class);
        var expiry = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(sessions).extend(eq(1L),now.capture(),expiry.capture());
        assertEquals(Duration.ofHours(hours),Duration.between(now.getValue(),expiry.getValue()));
        session.setRevokedAt(LocalDateTime.now());
        assertFalse(call(sessions,"/api/auth/keep-alive"));
        session.setRevokedAt(null);
        session.setExpiresAt(LocalDateTime.now().minusSeconds(1));
        assertFalse(call(sessions,"/api/auth/keep-alive"));
        verify(sessions,times(1)).extend(anyLong(),any(),any());
    }

    private boolean call(UserSessionRepository repo,String path) throws Exception {
        var request = new MockHttpServletRequest("POST",path);
        request.setServletPath(path);
        request.addHeader("Authorization","Bearer test");
        try {
            new SessionAuthenticationFilter(repo).doFilter(request,new MockHttpServletResponse(),new MockFilterChain());
            return SecurityContextHolder.getContext().getAuthentication()!=null;
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
