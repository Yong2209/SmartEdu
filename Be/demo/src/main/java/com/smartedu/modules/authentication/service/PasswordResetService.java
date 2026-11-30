package com.smartedu.modules.authentication.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Locale;

import jakarta.transaction.Transactional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.modules.authentication.client.EmailVerificationClient;
import com.smartedu.modules.authentication.dto.request.ForgotPasswordRequest;
import com.smartedu.modules.authentication.dto.request.ResetPasswordRequest;
import com.smartedu.modules.authentication.dto.response.OtpDeliveryResponse;
import com.smartedu.modules.authentication.entity.PasswordResetToken;
import com.smartedu.modules.authentication.repository.PasswordResetTokenRepository;
import com.smartedu.modules.authentication.repository.UserSessionRepository;
import com.smartedu.modules.user_management.entity.User;
import com.smartedu.modules.user_management.repository.UserRepository;

@Service
public class PasswordResetService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String INVALID_OTP_MESSAGE = "Mã OTP không chính xác hoặc đã hết hạn.";

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final UserSessionRepository sessionRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailVerificationClient emailClient;
    private final int expirationMinutes;
    private final int maxOtpAttempts;
    private final int otpResendIntervalSeconds;

    public PasswordResetService(
            UserRepository userRepository,
            PasswordResetTokenRepository tokenRepository,
            UserSessionRepository sessionRepository,
            PasswordEncoder passwordEncoder,
            EmailVerificationClient emailClient,
            @Value("${smartedu.auth.password-reset-expiration-minutes:30}") int expirationMinutes,
            @Value("${smartedu.auth.max-email-otp-attempts:5}") int maxOtpAttempts,
            @Value("${smartedu.auth.otp-resend-interval-seconds:60}") int otpResendIntervalSeconds) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.sessionRepository = sessionRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailClient = emailClient;
        this.expirationMinutes = expirationMinutes;
        this.maxOtpAttempts = maxOtpAttempts;
        this.otpResendIntervalSeconds = Math.max(1, otpResendIntervalSeconds);
    }

    @Transactional
    public OtpDeliveryResponse requestReset(ForgotPasswordRequest request) {
        var userOptional = userRepository.findByEmail(request.email().trim().toLowerCase());
        if (userOptional.isEmpty()) {
            return new OtpDeliveryResponse(otpResendIntervalSeconds);
        }

        User user = userOptional.get();
        int secondsToWait = tokenRepository.findTopByUserIdOrderByCreatedAtDesc(user.getId())
                .map(token -> secondsUntilResend(token.getCreatedAt()))
                .orElse(0);
        if (secondsToWait > 0) {
            return new OtpDeliveryResponse(secondsToWait);
        }

        createAndSendOtp(user);
        return new OtpDeliveryResponse(otpResendIntervalSeconds);
    }

    @Transactional(dontRollbackOn = BusinessException.class)
    public void resetPassword(ResetPasswordRequest request) {
        User user = userRepository.findByEmail(request.email().trim().toLowerCase())
                .orElseThrow(() -> new BusinessException(INVALID_OTP_MESSAGE, HttpStatus.BAD_REQUEST));
        PasswordResetToken resetToken = tokenRepository
                .findTopByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(user.getId())
                .orElseThrow(() -> new BusinessException(INVALID_OTP_MESSAGE, HttpStatus.BAD_REQUEST));

        if (!resetToken.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new BusinessException("Mã OTP đã hết hạn. Hãy yêu cầu mã mới.", HttpStatus.GONE);
        }
        if (resetToken.getAttemptCount() >= maxOtpAttempts) {
            throw new BusinessException(
                    "Bạn đã nhập sai quá số lần cho phép. Hãy yêu cầu mã mới sau thời gian chờ.",
                    HttpStatus.TOO_MANY_REQUESTS
            );
        }

        String suppliedHash = hashToken(request.otp());
        if (!MessageDigest.isEqual(
                suppliedHash.getBytes(StandardCharsets.UTF_8),
                resetToken.getTokenHash().getBytes(StandardCharsets.UTF_8))) {
            resetToken.setAttemptCount(resetToken.getAttemptCount() + 1);
            tokenRepository.save(resetToken);
            throw new BusinessException("Mã OTP không chính xác.", HttpStatus.BAD_REQUEST);
        }

        user.setPasswordHash(passwordEncoder.encode(request.password()));
        userRepository.save(user);
        resetToken.setUsedAt(LocalDateTime.now());
        tokenRepository.save(resetToken);

        sessionRepository.findByUserIdOrderByCreatedAtDesc(user.getId()).forEach(session -> {
            session.setRevokedAt(LocalDateTime.now());
            sessionRepository.save(session);
        });
    }

    private void createAndSendOtp(User user) {
        String otp = String.format(Locale.ROOT, "%06d", SECURE_RANDOM.nextInt(1_000_000));
        PasswordResetToken resetToken = new PasswordResetToken();
        resetToken.setUser(user);
        resetToken.setTokenHash(hashToken(otp));
        resetToken.setExpiresAt(LocalDateTime.now().plusMinutes(expirationMinutes));
        resetToken.setAttemptCount(0);
        tokenRepository.save(resetToken);
        emailClient.sendPasswordResetOtp(user.getEmail(), otp);
    }

    private int secondsUntilResend(LocalDateTime lastSentAt) {
        if (lastSentAt == null) {
            return 0;
        }
        long remainingMillis = Duration.between(
                LocalDateTime.now(),
                lastSentAt.plusSeconds(otpResendIntervalSeconds)
        ).toMillis();
        return remainingMillis <= 0 ? 0 : (int) Math.min(Integer.MAX_VALUE, (remainingMillis + 999) / 1000);
    }

    private String hashToken(String token) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
