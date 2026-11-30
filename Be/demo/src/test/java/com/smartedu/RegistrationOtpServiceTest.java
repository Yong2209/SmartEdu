package com.smartedu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.modules.authentication.client.EmailVerificationClient;
import com.smartedu.modules.authentication.dto.request.RegisterRequest;
import com.smartedu.modules.authentication.dto.request.ResendVerificationRequest;
import com.smartedu.modules.authentication.dto.request.VerifyEmailRequest;
import com.smartedu.modules.authentication.entity.EmailOtp;
import com.smartedu.modules.authentication.repository.EmailOtpRepository;
import com.smartedu.modules.authentication.service.RegistrationService;
import com.smartedu.modules.user_management.entity.Role;
import com.smartedu.modules.user_management.entity.User;
import com.smartedu.modules.user_management.repository.RoleRepository;
import com.smartedu.modules.user_management.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class RegistrationOtpServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private RoleRepository roleRepository;
    @Mock private EmailOtpRepository emailOtpRepository;
    @Mock private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;
    @Mock private EmailVerificationClient emailClient;

    private RegistrationService service;
    private User user;

    @BeforeEach
    void setUp() {
        service = new RegistrationService(
                userRepository,
                roleRepository,
                emailOtpRepository,
                passwordEncoder,
                emailClient,
                15,
                5,
                60
        );
        user = new User();
        user.setId(51L);
        user.setEmail("student@example.com");
        user.setAccountStatus("PENDING");
    }

    @Test
    void registrationStoresOnlyOtpHashAndSendsSixDigitCode() {
        Role studentRole = new Role();
        when(roleRepository.findByCode("STUDENT")).thenReturn(Optional.of(studentRole));
        when(passwordEncoder.encode("Password123!"))
                .thenReturn("encoded-password");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(51L);
            user.setEmail(saved.getEmail());
            return saved;
        });
        when(emailOtpRepository.save(any(EmailOtp.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.register(new RegisterRequest(
                "Student Name", "student@example.com", null, null, null, "Password123!"
        ));

        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailClient).sendOtp(eq("student@example.com"), otpCaptor.capture());
        String deliveredOtp = otpCaptor.getValue();
        assertThat(deliveredOtp).matches("\\d{6}");
        ArgumentCaptor<EmailOtp> storedCaptor = ArgumentCaptor.forClass(EmailOtp.class);
        verify(emailOtpRepository).save(storedCaptor.capture());
        assertThat(storedCaptor.getValue().getOtpHash()).isNotEqualTo(deliveredOtp);
        assertThat(storedCaptor.getValue().getExpiresAt()).isAfter(LocalDateTime.now());
        assertThat(storedCaptor.getValue().getAttemptCount()).isZero();
        assertThat(response.message()).contains("đã được gửi");
        assertThat(response.resendAfterSeconds()).isEqualTo(60);
        assertThat(response.toString()).doesNotContain(deliveredOtp);
    }

    @Test
    void wrongCodeIncrementsPersistentAttemptCounterAndCorrectCodeIsOneTime() throws Exception {
        EmailOtp otp = new EmailOtp();
        otp.setUser(user);
        otp.setEmail(user.getEmail());
        otp.setOtpHash(sha256Hex("004271"));
        otp.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        otp.setAttemptCount(0);
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(emailOtpRepository.findTopByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(user.getId()))
                .thenReturn(Optional.of(otp));
        when(emailOtpRepository.save(any(EmailOtp.class))).thenAnswer(invocation -> invocation.getArgument(0));

        assertThatThrownBy(() -> service.verifyEmail(new VerifyEmailRequest(user.getEmail(), "111111")))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Mã xác thực không chính xác.");
        assertThat(otp.getAttemptCount()).isEqualTo(1);
        verify(emailOtpRepository).save(otp);

        service.verifyEmail(new VerifyEmailRequest(user.getEmail(), "004271"));
        assertThat(otp.getUsedAt()).isNotNull();
        assertThat(user.getEmailVerifiedAt()).isNotNull();
        assertThat(user.getAccountStatus()).isEqualTo("ACTIVE");
        assertThatThrownBy(() -> service.verifyEmail(new VerifyEmailRequest(user.getEmail(), "004271")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("đã được xác thực");
    }

    @Test
    void resendUsesCooldownAndWrongAttemptLimit() {
        EmailOtp lastOtp = new EmailOtp();
        lastOtp.setCreatedAt(LocalDateTime.now());
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(emailOtpRepository.findTopByUserIdOrderByCreatedAtDesc(user.getId()))
                .thenReturn(Optional.of(lastOtp));

        assertThatThrownBy(() -> service.resendVerification(new ResendVerificationRequest(user.getEmail())))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("đợi thêm")
                .extracting(error -> ((BusinessException) error).getStatus())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        verify(emailClient, never()).sendOtp(any(), any());

        when(emailOtpRepository.findTopByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(user.getId()))
                .thenReturn(Optional.of(newOtp("000001", 5, LocalDateTime.now().plusMinutes(5))));
        assertThatThrownBy(() -> service.verifyEmail(new VerifyEmailRequest(user.getEmail(), "000001")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("quá số lần cho phép");
    }

    private EmailOtp newOtp(String value, int attempts, LocalDateTime expiration) {
        EmailOtp otp = new EmailOtp();
        otp.setUser(user);
        otp.setEmail(user.getEmail());
        otp.setOtpHash(sha256Hex(value));
        otp.setExpiresAt(expiration);
        otp.setAttemptCount(attempts);
        return otp;
    }

    private String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte part : digest) result.append(String.format("%02x", part & 0xff));
            return result.toString();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
