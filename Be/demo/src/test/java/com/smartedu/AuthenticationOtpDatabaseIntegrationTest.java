package com.smartedu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.modules.authentication.client.EmailVerificationClient;
import com.smartedu.modules.authentication.dto.request.ForgotPasswordRequest;
import com.smartedu.modules.authentication.dto.request.RegisterRequest;
import com.smartedu.modules.authentication.dto.request.ResetPasswordRequest;
import com.smartedu.modules.authentication.dto.request.VerifyEmailRequest;
import com.smartedu.modules.authentication.repository.EmailOtpRepository;
import com.smartedu.modules.authentication.repository.PasswordResetTokenRepository;
import com.smartedu.modules.authentication.service.PasswordResetService;
import com.smartedu.modules.authentication.service.RegistrationService;
import com.smartedu.modules.user_management.repository.RoleRepository;
import com.smartedu.modules.user_management.repository.UserRepository;

@SpringBootTest
@Transactional
class AuthenticationOtpDatabaseIntegrationTest {

    @Autowired private RegistrationService registrationService;
    @Autowired private PasswordResetService passwordResetService;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private EmailOtpRepository emailOtpRepository;
    @Autowired private PasswordResetTokenRepository resetTokenRepository;

    @MockitoBean private EmailVerificationClient emailClient;

    @BeforeEach
    void resetEmailClient() {
        reset(emailClient);
    }

    @Test
    void registrationAndPasswordResetOtpLifecyclePersistsInSqlServer() {
        var studentRole = roleRepository.findByCode("STUDENT").orElse(null);
        org.junit.jupiter.api.Assumptions.assumeTrue(
                studentRole != null,
                "The configured SmartEdu database needs the existing STUDENT role for this integration check."
        );

        String email = "otp-integration-" + UUID.randomUUID() + "@example.test";
        AtomicReference<String> verificationOtp = new AtomicReference<>();
        doAnswer(invocation -> {
            verificationOtp.set(invocation.getArgument(1));
            return null;
        }).when(emailClient).sendOtp(eq(email), anyString());

        var registered = registrationService.register(new RegisterRequest(
                "OTP Integration", email, null, null, null, "SafePassword123!"
        ));
        var user = userRepository.findById(registered.userId()).orElseThrow();
        var storedVerificationOtp = emailOtpRepository
                .findTopByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(user.getId()).orElseThrow();

        assertThat(verificationOtp.get()).matches("\\d{6}");
        assertThat(storedVerificationOtp.getOtpHash()).isNotEqualTo(verificationOtp.get());
        assertThat(registered.toString()).doesNotContain(verificationOtp.get());

        String wrongVerificationOtp = verificationOtp.get().equals("000000") ? "000001" : "000000";
        assertThatThrownBy(() -> registrationService.verifyEmail(
                new VerifyEmailRequest(email, wrongVerificationOtp)
        )).isInstanceOf(BusinessException.class);
        assertThat(emailOtpRepository.findById(storedVerificationOtp.getId()).orElseThrow().getAttemptCount())
                .isEqualTo(1);

        registrationService.verifyEmail(new VerifyEmailRequest(email, verificationOtp.get()));
        assertThat(emailOtpRepository.findById(storedVerificationOtp.getId()).orElseThrow().getUsedAt()).isNotNull();
        assertThat(userRepository.findById(user.getId()).orElseThrow().getEmailVerifiedAt()).isNotNull();

        AtomicReference<String> resetOtp = new AtomicReference<>();
        doAnswer(invocation -> {
            resetOtp.set(invocation.getArgument(1));
            return null;
        }).when(emailClient).sendPasswordResetOtp(eq(email), anyString());
        passwordResetService.requestReset(new ForgotPasswordRequest(email));

        var storedResetOtp = resetTokenRepository
                .findTopByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(user.getId()).orElseThrow();
        assertThat(resetOtp.get()).matches("\\d{6}");
        assertThat(storedResetOtp.getTokenHash()).isNotEqualTo(resetOtp.get());

        String wrongResetOtp = resetOtp.get().equals("000000") ? "000001" : "000000";
        assertThatThrownBy(() -> passwordResetService.resetPassword(new ResetPasswordRequest(
                email, wrongResetOtp, "NewSafePassword123!"
        ))).isInstanceOf(BusinessException.class);
        assertThat(resetTokenRepository.findById(storedResetOtp.getId()).orElseThrow().getAttemptCount())
                .isEqualTo(1);

        passwordResetService.resetPassword(new ResetPasswordRequest(
                email, resetOtp.get(), "NewSafePassword123!"
        ));
        assertThat(resetTokenRepository.findById(storedResetOtp.getId()).orElseThrow().getUsedAt()).isNotNull();
        assertThat(userRepository.findById(user.getId()).orElseThrow().getPasswordHash())
                .isNotEqualTo("NewSafePassword123!");
    }
}
