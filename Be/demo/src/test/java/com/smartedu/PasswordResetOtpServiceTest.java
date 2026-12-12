package com.smartedu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.modules.authentication.client.EmailVerificationClient;
import com.smartedu.modules.authentication.dto.request.ForgotPasswordRequest;
import com.smartedu.modules.authentication.dto.request.ResetPasswordRequest;
import com.smartedu.modules.authentication.entity.PasswordResetToken;
import com.smartedu.modules.authentication.repository.PasswordResetTokenRepository;
import com.smartedu.modules.authentication.repository.UserSessionRepository;
import com.smartedu.modules.authentication.service.PasswordResetService;
import com.smartedu.modules.user_management.entity.User;
import com.smartedu.modules.user_management.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class PasswordResetOtpServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private PasswordResetTokenRepository tokenRepository;
    @Mock private UserSessionRepository sessionRepository;
    @Mock private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;
    @Mock private EmailVerificationClient emailClient;

    private PasswordResetService service;
    private User user;

    @BeforeEach
    void setUp() {
        service = new PasswordResetService(
                userRepository,
                tokenRepository,
                sessionRepository,
                passwordEncoder,
                emailClient,
                30,
                3,
                60
        );
        user = new User();
        user.setId(81L);
        user.setEmail("student@example.com");
    }

    @Test
    void requestSendsSixDigitOtpAndRespectsResendCooldown() {
        AtomicReference<PasswordResetToken> latest = new AtomicReference<>();
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(tokenRepository.findTopByUserIdOrderByCreatedAtDesc(user.getId()))
                .thenAnswer(ignored -> Optional.ofNullable(latest.get()));
        when(tokenRepository.save(any(PasswordResetToken.class))).thenAnswer(invocation -> {
            PasswordResetToken token = invocation.getArgument(0);
            token.setCreatedAt(LocalDateTime.now());
            latest.set(token);
            return token;
        });

        var firstResponse = service.requestReset(new ForgotPasswordRequest(user.getEmail()));
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailClient).sendPasswordResetOtp(eq(user.getEmail()), otpCaptor.capture());
        String deliveredOtp = otpCaptor.getValue();
        assertThat(deliveredOtp).matches("\\d{6}");
        assertThat(latest.get().getTokenHash()).isNotEqualTo(deliveredOtp);
        assertThat(latest.get().getAttemptCount()).isZero();
        assertThat(firstResponse.resendAfterSeconds()).isEqualTo(60);
        assertThat(firstResponse.toString()).doesNotContain(deliveredOtp);

        var cooldownResponse = service.requestReset(new ForgotPasswordRequest(user.getEmail()));
        assertThat(cooldownResponse.resendAfterSeconds()).isBetween(1, 60);
        verify(emailClient).sendPasswordResetOtp(user.getEmail(), deliveredOtp);
    }

    @Test
    void wrongOtpCountsAttemptsThenCorrectOtpResetsPasswordOnce() throws Exception {
        PasswordResetToken token = token("123456", 0, LocalDateTime.now().plusMinutes(10));
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(tokenRepository.findTopByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(user.getId()))
                .thenAnswer(ignored -> token.getUsedAt() == null ? Optional.of(token) : Optional.empty());
        when(tokenRepository.save(any(PasswordResetToken.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(passwordEncoder.encode("NewPassword123!" )).thenReturn("encoded-new-password");
        when(sessionRepository.findByUserIdOrderByCreatedAtDesc(user.getId())).thenReturn(java.util.List.of());

        assertThatThrownBy(() -> service.resetPassword(new ResetPasswordRequest(
                user.getEmail(), "654321", "NewPassword123!"
        )))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Mã OTP không chính xác.");
        assertThat(token.getAttemptCount()).isEqualTo(1);

        service.resetPassword(new ResetPasswordRequest(user.getEmail(), "123456", "NewPassword123!"));
        assertThat(token.getUsedAt()).isNotNull();
        assertThat(user.getPasswordHash()).isEqualTo("encoded-new-password");
        assertThatThrownBy(() -> service.resetPassword(new ResetPasswordRequest(
                user.getEmail(), "123456", "NewPassword123!"
        )))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("không chính xác hoặc đã hết hạn");
    }

    @Test
    void expiredAndExhaustedCodesAreRejected() throws Exception {
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        PasswordResetToken expired = token("123456", 0, LocalDateTime.now().minusSeconds(1));
        when(tokenRepository.findTopByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(user.getId()))
                .thenReturn(Optional.of(expired));
        assertThatThrownBy(() -> service.resetPassword(new ResetPasswordRequest(
                user.getEmail(), "123456", "NewPassword123!"
        )))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("đã hết hạn");

        PasswordResetToken exhausted = token("123456", 3, LocalDateTime.now().plusMinutes(10));
        when(tokenRepository.findTopByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(user.getId()))
                .thenReturn(Optional.of(exhausted));
        assertThatThrownBy(() -> service.resetPassword(new ResetPasswordRequest(
                user.getEmail(), "123456", "NewPassword123!"
        )))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getStatus())
                        .isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
        verify(emailClient, never()).sendPasswordResetOtp(any(), any());
    }

    @Test
    void unknownEmailReturnsNotFoundWithoutCreatingOrSendingOtp() {
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.requestReset(new ForgotPasswordRequest(user.getEmail())))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(error.getMessage()).isEqualTo("Email này chưa được đăng ký.");
                });
        verifyNoInteractions(tokenRepository, emailClient);
    }

    private PasswordResetToken token(String otp, int attempts, LocalDateTime expiresAt) throws Exception {
        PasswordResetToken token = new PasswordResetToken();
        token.setUser(user);
        token.setTokenHash(hash(otp));
        token.setExpiresAt(expiresAt);
        token.setAttemptCount(attempts);
        return token;
    }

    private String hash(String value) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    }
}
