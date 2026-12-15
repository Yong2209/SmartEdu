package com.smartedu.modules.authentication.service;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Locale;

import jakarta.transaction.Transactional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.modules.authentication.client.EmailVerificationClient;
import com.smartedu.modules.authentication.dto.request.RegisterRequest;
import com.smartedu.modules.authentication.dto.request.ResendVerificationRequest;
import com.smartedu.modules.authentication.dto.request.VerifyEmailRequest;
import com.smartedu.modules.authentication.dto.response.LoginResponse;
import com.smartedu.modules.authentication.dto.response.RegisterResponse;
import com.smartedu.modules.authentication.entity.EmailOtp;
import com.smartedu.modules.authentication.repository.EmailOtpRepository;
import com.smartedu.modules.authentication.dto.response.OtpDeliveryResponse;
import com.smartedu.modules.user_management.entity.Role;
import com.smartedu.modules.user_management.entity.User;
import com.smartedu.modules.user_management.repository.RoleRepository;
import com.smartedu.modules.user_management.repository.UserRepository;

@Service
public class RegistrationService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final EmailOtpRepository emailOtpRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailVerificationClient emailClient;
    private final AuthenticationService authenticationService;
    private final int otpExpirationMinutes;
    private final int maxOtpAttempts;
    private final int otpResendIntervalSeconds;

    public RegistrationService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            EmailOtpRepository emailOtpRepository,
            PasswordEncoder passwordEncoder,
            EmailVerificationClient emailClient,
            AuthenticationService authenticationService,
            @Value("${smartedu.auth.email-otp-expiration-minutes:15}") int otpExpirationMinutes,
            @Value("${smartedu.auth.max-email-otp-attempts:5}") int maxOtpAttempts,
            @Value("${smartedu.auth.otp-resend-interval-seconds:60}") int otpResendIntervalSeconds) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.emailOtpRepository = emailOtpRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailClient = emailClient;
        this.authenticationService = authenticationService;
        this.otpExpirationMinutes = otpExpirationMinutes;
        this.maxOtpAttempts = maxOtpAttempts;
        this.otpResendIntervalSeconds = Math.max(1, otpResendIntervalSeconds);
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase();

        if (userRepository.existsByEmail(email) || userRepository.existsByUsername(email)) {
            throw new BusinessException("Email has already been registered");
        }

        Role studentRole = roleRepository.findByCode("STUDENT")
                .orElseThrow(() -> new BusinessException("STUDENT role is not configured"));

        User user = new User();
        user.setRole(studentRole);
        user.setUsername(email);
        user.setFullName(request.fullName().trim());
        user.setEmail(email);
        user.setPhone(normalizeOptional(request.phone()));
        user.setGender(normalizeOptional(request.gender()));
        user.setAddress(normalizeOptional(request.address()));
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setAccountStatus("PENDING");

        User savedUser = userRepository.save(user);
        sendVerificationOtp(savedUser);

        return new RegisterResponse(
                savedUser.getId(),
                savedUser.getEmail(),
                savedUser.getAccountStatus(),
                "Đăng ký thành công. Mã xác thực đã được gửi đến email của bạn.",
                otpResendIntervalSeconds);
    }

    @Transactional
    public User registerByAdmin(
            String fullName,
            String emailValue,
            String usernameValue,
            String studentCode,
            String rawPassword,
            String roleCode
    ) {
        String email = emailValue.trim().toLowerCase();
        String username = usernameValue.trim();
        String normalizedRoleCode = roleCode.trim().toUpperCase();

        if (userRepository.existsByEmail(email) || userRepository.existsByUsername(username)) {
            throw new BusinessException("Email hoặc tên đăng nhập đã được sử dụng.");
        }
        if (studentCode != null && !studentCode.isBlank()
                && userRepository.existsByStudentCode(studentCode.trim())) {
            throw new BusinessException("Mã định danh đã được sử dụng.");
        }

        Role role = roleRepository.findByCode(normalizedRoleCode)
                .orElseThrow(() -> new BusinessException("Không tìm thấy vai trò."));

        User user = new User();
        user.setRole(role);
        user.setStudentCode(studentCode == null || studentCode.isBlank() ? null : studentCode.trim());
        user.setUsername(username);
        user.setFullName(fullName.trim());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        // Admin approval authorizes login without claiming proof of mailbox ownership.
        user.setAccountStatus("ACTIVE");
        return userRepository.save(user);
    }

    @Transactional
    public void restartEmailVerificationForAdmin(User user) {
        ensureResendAllowed(user);
        user.setEmailVerifiedAt(null);
        user.setAccountStatus("PENDING");
        user.setLockedAt(null);
        sendVerificationOtp(user);
    }

    @Transactional
    public OtpDeliveryResponse resendVerification(ResendVerificationRequest request) {
        String email = request.email().trim().toLowerCase();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BusinessException("Không tìm thấy tài khoản.", HttpStatus.NOT_FOUND));

        requirePendingVerification(user);

        ensureResendAllowed(user);
        sendVerificationOtp(user);
        return new OtpDeliveryResponse(otpResendIntervalSeconds);
    }

    @Transactional(dontRollbackOn = BusinessException.class)
    public LoginResponse verifyEmail(VerifyEmailRequest request) {
        String email = request.email().trim().toLowerCase();
        // Serialize verification attempts so only the first successful request can issue a session.
        User user = userRepository.findForEmailVerification(email)
                .orElseThrow(() -> new BusinessException("Không tìm thấy tài khoản.", HttpStatus.NOT_FOUND));

        requirePendingVerification(user);

        EmailOtp otp = emailOtpRepository
                .findTopByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(user.getId())
                .orElseThrow(() -> new BusinessException("Không tìm thấy mã xác thực. Hãy gửi lại mã mới.", HttpStatus.NOT_FOUND));

        if (!otp.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new BusinessException("Mã xác thực đã hết hạn. Hãy gửi lại mã mới.", HttpStatus.GONE);
        }

        if (otp.getAttemptCount() >= maxOtpAttempts) {
            throw new BusinessException("Bạn đã nhập sai quá số lần cho phép. Hãy gửi lại mã mới sau thời gian chờ.", HttpStatus.TOO_MANY_REQUESTS);
        }

        if (!java.security.MessageDigest.isEqual(
                constantTimeHexSha256(request.otp()).getBytes(StandardCharsets.UTF_8),
                otp.getOtpHash().getBytes(StandardCharsets.UTF_8))) {
            otp.setAttemptCount(otp.getAttemptCount() + 1);
            emailOtpRepository.save(otp);
            throw new BusinessException("Mã xác thực không chính xác.", HttpStatus.BAD_REQUEST);
        }

        otp.setUsedAt(LocalDateTime.now());
        emailOtpRepository.save(otp);

        user.setEmailVerifiedAt(LocalDateTime.now());
        user.setAccountStatus("ACTIVE");
        userRepository.save(user);
        if (!"STUDENT".equals(user.getRole().getCode())) return null;
        return authenticationService.createSession(user, false);
    }

    private void requirePendingVerification(User user) {
        if (user.getEmailVerifiedAt() != null) {
            throw new BusinessException("Email này đã được xác thực.", HttpStatus.CONFLICT);
        }
        if (!"PENDING".equals(user.getAccountStatus()) || user.getLockedAt() != null) {
            throw new BusinessException("Tài khoản không ở trạng thái chờ xác thực.", HttpStatus.CONFLICT);
        }
    }

    private void sendVerificationOtp(User user) {
        String otp = String.format(Locale.ROOT, "%06d", SECURE_RANDOM.nextInt(1_000_000));
        String otpHash = constantTimeHexSha256(otp);

        EmailOtp emailOtp = new EmailOtp();
        emailOtp.setUser(user);
        emailOtp.setEmail(user.getEmail());
        emailOtp.setOtpHash(otpHash);
        emailOtp.setExpiresAt(LocalDateTime.now().plusMinutes(otpExpirationMinutes));
        emailOtp.setAttemptCount(0);
        emailOtpRepository.save(emailOtp);

        emailClient.sendOtp(user.getEmail(), otp);
    }

    private void ensureResendAllowed(User user) {
        emailOtpRepository.findTopByUserIdOrderByCreatedAtDesc(user.getId())
                .map(otp -> secondsUntilResend(otp.getCreatedAt()))
                .filter(seconds -> seconds > 0)
                .ifPresent(seconds -> {
                    throw new BusinessException(
                            "Vui lòng đợi thêm " + seconds + " giây trước khi gửi lại mã OTP.",
                            HttpStatus.TOO_MANY_REQUESTS
                    );
                });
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

    private String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private String constantTimeHexSha256(String value) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(hash.length * 2);
            for (byte part : hash) {
                result.append(String.format("%02x", part & 0xff));
            }
            return result.toString();
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
