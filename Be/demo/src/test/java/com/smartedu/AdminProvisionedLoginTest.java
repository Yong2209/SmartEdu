package com.smartedu;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.modules.authentication.client.EmailVerificationClient;
import com.smartedu.modules.authentication.dto.request.LoginRequest;
import com.smartedu.modules.authentication.repository.EmailOtpRepository;
import com.smartedu.modules.authentication.repository.UserSessionRepository;
import com.smartedu.modules.authentication.service.AuthenticationService;
import com.smartedu.modules.authentication.service.RegistrationService;
import com.smartedu.modules.user_management.entity.Role;
import com.smartedu.modules.user_management.entity.User;
import com.smartedu.modules.user_management.repository.RoleRepository;
import com.smartedu.modules.user_management.repository.UserRepository;

class AdminProvisionedLoginTest {
    private final UserRepository users = mock(UserRepository.class);
    private final RoleRepository roles = mock(RoleRepository.class);
    private final EmailOtpRepository codes = mock(EmailOtpRepository.class);
    private final EmailVerificationClient mail = mock(EmailVerificationClient.class);
    private final PasswordEncoder passwords = mock(PasswordEncoder.class);
    private final UserSessionRepository sessions = mock(UserSessionRepository.class);
    private final AuthenticationService auth = new AuthenticationService(users, sessions, passwords, 86400000);
    private final RegistrationService registration = new RegistrationService(users, roles, codes, passwords, mail, auth, 15, 5, 60);
    private final String email = "login@example.test";
    private final LoginRequest request = new LoginRequest(email, "test-only", false);

    private User provision(String code) {
        Role role = new Role();
        role.setCode(code);
        when(roles.findByCode(code)).thenReturn(Optional.of(role));
        when(passwords.encode("test-only")).thenReturn("hash");
        when(passwords.matches("test-only", "hash")).thenReturn(true);
        when(users.save(any())).thenAnswer(i -> i.getArgument(0));
        User user = registration.registerByAdmin("Sample", email, "sample", null, "test-only", code);
        user.setId(42L);
        when(users.findByEmail(email)).thenReturn(Optional.of(user));
        return user;
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "STUDENT"})
    void immediateLoginWithoutOtp(String code) {
        User user = provision(code);
        assertThat(user.getAccountStatus()).isEqualTo("ACTIVE");
        assertThat(user.getEmailVerifiedAt()).isNull();
        verifyNoInteractions(mail, codes);
        when(users.adminApprovals(42L, email)).thenReturn(1L);
        assertThat(auth.login(request)).isNotNull();
        verify(sessions).save(any());
    }

    @Test
    void legacyPendingNeedsCorrectPasswordAndOriginalApproval() {
        User user = provision("ADMIN");
        user.setAccountStatus("PENDING");
        assertThatThrownBy(() -> auth.login(request)).isInstanceOf(BusinessException.class);
        when(users.adminApprovals(42L, email)).thenReturn(1L);
        assertThatThrownBy(() -> auth.login(new LoginRequest(email, "wrong", false))).isInstanceOf(BusinessException.class);
        assertThat(user.getAccountStatus()).isEqualTo("PENDING");
        verifyNoInteractions(sessions);
        auth.login(request);
        assertThat(user.getAccountStatus()).isEqualTo("ACTIVE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"LOCKED", "DISABLED"})
    void approvalDoesNotOverrideRestrictions(String status) {
        User user = provision("ADMIN");
        user.setAccountStatus(status);
        when(users.adminApprovals(42L, email)).thenReturn(1L);
        assertThatThrownBy(() -> auth.login(request)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(sessions);
    }
}
