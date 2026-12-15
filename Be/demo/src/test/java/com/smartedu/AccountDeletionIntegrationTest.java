package com.smartedu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.common.security.AdminAccessGuard;
import com.smartedu.modules.authentication.client.EmailVerificationClient;
import com.smartedu.modules.authentication.dto.request.*;
import com.smartedu.modules.authentication.repository.*;
import com.smartedu.modules.authentication.service.*;
import com.smartedu.modules.user_management.entity.User;
import com.smartedu.modules.user_management.repository.UserRepository;
import com.smartedu.modules.user_management.service.AdminUserService;

@SpringBootTest
@Transactional
class AccountDeletionIntegrationTest {
    @Autowired AdminUserService admin;
    @Autowired RegistrationService registration;
    @Autowired AuthenticationService auth;
    @Autowired PasswordResetService passwords;
    @Autowired UserRepository users;
    @Autowired EmailOtpRepository codes;
    @Autowired PasswordResetTokenRepository resets;
    @Autowired UserSessionRepository sessions;
    @MockitoBean AdminAccessGuard guard;
    @MockitoBean EmailVerificationClient mail;

    @Test
    void deleteThenRegisterSameEmailAndVerifyNewOtp() {
        String email = UUID.randomUUID() + "@example.test";
        var request = new RegisterRequest("Test", email, null, null, null, "SampleTest123!");
        var actor = registration.registerByAdmin("Actor", "a" + email, "a" + email, null, "SampleTest123!", "ADMIN");
        when(guard.requireAdmin()).thenReturn(actor);
        Long oldId = registration.register(request).userId();
        var first = ArgumentCaptor.forClass(String.class);
        verify(mail).sendOtp(eq(email), first.capture());
        registration.verifyEmail(new VerifyEmailRequest(email, first.getValue()));
        auth.login(new LoginRequest(email, request.password(), false));
        passwords.requestReset(new ForgotPasswordRequest(email));
        assertThat(sessions.findByUserIdOrderByCreatedAtDesc(oldId)).isNotEmpty();
        assertThat(resets.findByUserIdOrderByCreatedAtDesc(oldId)).isNotEmpty();
        admin.delete(oldId);
        users.flush();
        assertThat(users.findByEmail(email)).isEmpty();
        assertThat(users.findAllByOrderByCreatedAtDesc()).extracting(User::getId).doesNotContain(oldId);
        assertThat(sessions.findByUserIdOrderByCreatedAtDesc(oldId)).isEmpty();
        assertThat(codes.findByUserIdOrderByCreatedAtDesc(oldId)).isEmpty();
        assertThat(resets.findByUserIdOrderByCreatedAtDesc(oldId)).isEmpty();
        clearInvocations(mail);
        Long newId = registration.register(request).userId();
        assertThat(newId).isNotEqualTo(oldId);
        var second = ArgumentCaptor.forClass(String.class);
        verify(mail).sendOtp(eq(email), second.capture());
        assertThat(users.findById(newId).orElseThrow().getAccountStatus()).isEqualTo("PENDING");
        var verified = registration.verifyEmail(new VerifyEmailRequest(email, second.getValue()));
        assertThat(verified.userId()).isEqualTo(newId);
        assertThat(verified.role()).isEqualTo("STUDENT");
        assertThat(verified.accessToken()).isNotBlank();
        assertThat(sessions.findByUserIdOrderByCreatedAtDesc(newId)).hasSize(1);
        assertThatThrownBy(() -> registration.verifyEmail(new VerifyEmailRequest(email, second.getValue())))
                .isInstanceOf(BusinessException.class);
        assertThat(sessions.findByUserIdOrderByCreatedAtDesc(newId)).hasSize(1);
    }

    @Test
    void pendingAccountDoesNotCarryOtpOrResendCooldownToNewRegistration() {
        String email = UUID.randomUUID() + "@example.test";
        var request = new RegisterRequest("Pending", email, null, null, null, "ExamplePass123!");
        var actor = registration.registerByAdmin("Actor", "b" + email, "b" + email, null, "SampleTest123!", "ADMIN");
        when(guard.requireAdmin()).thenReturn(actor);
        Long oldId = registration.register(request).userId();
        assertThat(codes.findTopByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(oldId)).isPresent();
        admin.delete(oldId);
        var replacement = registration.register(request);
        verify(mail, times(2)).sendOtp(eq(email), anyString());
        assertThat(codes.findByUserIdOrderByCreatedAtDesc(oldId)).isEmpty();
        assertThat(codes.findByUserIdOrderByCreatedAtDesc(replacement.userId())).hasSize(1);
    }

    @Test
    void cannotDeleteSelf() {
        User actor = new User();
        actor.setId(42L);
        when(guard.requireAdmin()).thenReturn(actor);
        assertThatThrownBy(() -> admin.delete(42L)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("đang đăng nhập");
    }
}
