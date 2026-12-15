package com.smartedu.modules.user_management.service;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.common.security.AdminAccessGuard;
import com.smartedu.modules.authentication.repository.EmailOtpRepository;
import com.smartedu.modules.authentication.repository.PasswordResetTokenRepository;
import com.smartedu.modules.authentication.repository.UserSessionRepository;
import com.smartedu.modules.authentication.service.RegistrationService;
import com.smartedu.modules.system_monitoring.service.ActivityLogWriter;
import com.smartedu.modules.user_management.dto.admin.AdminUserDtos;
import com.smartedu.modules.user_management.entity.Role;
import com.smartedu.modules.user_management.entity.User;
import com.smartedu.modules.user_management.repository.RoleRepository;
import com.smartedu.modules.user_management.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AdminUserService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final RegistrationService registrationService;
    private final UserSessionRepository userSessionRepository;
    private final EmailOtpRepository emailOtpRepository;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final AdminAccessGuard adminAccessGuard;
    private final ActivityLogWriter activityLogWriter;

    @Transactional(readOnly = true)
    public List<AdminUserDtos.UserResponse> getUsers(String keyword) {
        adminAccessGuard.requireAdmin();
        String query = keyword == null ? "" : keyword.trim().toLowerCase();
        return userRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(user -> query.isEmpty()
                        || contains(user.getFullName(), query)
                        || contains(user.getUsername(), query)
                        || contains(user.getEmail(), query)
                        || contains(user.getStudentCode(), query)
                        || contains(user.getPhone(), query))
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AdminUserDtos.RoleResponse> getRoles() {
        adminAccessGuard.requireAdmin();
        return roleRepository.findAll().stream()
                .sorted((left, right) -> left.getName().compareToIgnoreCase(right.getName()))
                .map(role -> new AdminUserDtos.RoleResponse(role.getId(), role.getCode(), role.getName()))
                .toList();
    }

    @Transactional
    public AdminUserDtos.UserResponse create(AdminUserDtos.CreateRequest request) {
        User actor = adminAccessGuard.requireAdmin();
        User user = registrationService.registerByAdmin(
                request.fullName(), request.email(), request.username(), request.studentCode(),
                request.password(), request.roleCode());
        activityLogWriter.record(actor, "ADMIN_USER_CREATED", "USER", user.getId(),
                Map.of("email", user.getEmail(), "roleCode", user.getRole().getCode()));
        return toResponse(user);
    }

    @Transactional
    public AdminUserDtos.UserResponse update(Long userId, AdminUserDtos.UpdateRequest request) {
        User actor = adminAccessGuard.requireAdmin();
        User user = getUser(userId);
        String email = request.email().trim().toLowerCase();
        String username = request.username().trim();
        String studentCode = request.studentCode() == null || request.studentCode().isBlank()
                ? null : request.studentCode().trim();

        userRepository.findByEmail(email).filter(existing -> !existing.getId().equals(userId))
                .ifPresent(existing -> { throw new BusinessException("Email đã được sử dụng.", HttpStatus.CONFLICT); });
        userRepository.findByUsername(username).filter(existing -> !existing.getId().equals(userId))
                .ifPresent(existing -> { throw new BusinessException("Tên đăng nhập đã được sử dụng.", HttpStatus.CONFLICT); });
        if (studentCode != null) {
            userRepository.findByStudentCode(studentCode).filter(existing -> !existing.getId().equals(userId))
                    .ifPresent(existing -> { throw new BusinessException("Mã định danh đã được sử dụng.", HttpStatus.CONFLICT); });
        }

        boolean emailChanged = !user.getEmail().equalsIgnoreCase(email);
        user.setFullName(request.fullName().trim());
        user.setEmail(email);
        user.setUsername(username);
        user.setStudentCode(studentCode);
        User saved = userRepository.save(user);
        if (emailChanged) {
            registrationService.restartEmailVerificationForAdmin(saved);
            userSessionRepository.findByUserIdOrderByCreatedAtDesc(saved.getId()).forEach(session -> {
                session.setRevokedAt(java.time.LocalDateTime.now());
                userSessionRepository.save(session);
            });
            saved = userRepository.save(saved);
        }
        activityLogWriter.record(actor, "ADMIN_USER_UPDATED", "USER", saved.getId(),
                Map.of("email", saved.getEmail(), "username", saved.getUsername()));
        return toResponse(saved);
    }

    @Transactional
    public AdminUserDtos.UserResponse changeRole(Long userId, AdminUserDtos.ChangeRoleRequest request) {
        adminAccessGuard.requireAdmin();
        User user = getUser(userId);
        Role role = roleRepository.findByCode(request.roleCode().trim().toUpperCase())
                .orElseThrow(() -> new BusinessException("Không tìm thấy vai trò.", HttpStatus.NOT_FOUND));
        String previousRole = user.getRole().getCode();
        user.setRole(role);
        User saved = userRepository.save(user);
        activityLogWriter.record("ADMIN_USER_ROLE_CHANGED", "USER", saved.getId(),
                Map.of("from", previousRole, "to", role.getCode()));
        return toResponse(saved);
    }

    @Transactional
    public AdminUserDtos.UserResponse changeStatus(Long userId, AdminUserDtos.AccountStatusRequest request) {
        adminAccessGuard.requireAdmin();
        User user = getUser(userId);
        String status = request.status().trim().toUpperCase();

        if (!List.of("ACTIVE", "PENDING", "LOCKED").contains(status)) {
            throw new BusinessException("Trạng thái tài khoản không hợp lệ.", HttpStatus.BAD_REQUEST);
        }
        if ("ACTIVE".equals(status) && user.getEmailVerifiedAt() == null
                && userRepository.adminApprovals(userId, user.getEmail()) == 0) {
            throw new BusinessException("Tài khoản chưa xác thực email nên không thể kích hoạt.", HttpStatus.CONFLICT);
        }

        String previousStatus = user.getAccountStatus();
        user.setAccountStatus(status);
        user.setLockedAt("LOCKED".equals(status) ? java.time.LocalDateTime.now() : null);
        User saved = userRepository.save(user);
        if ("LOCKED".equals(status)) {
            userSessionRepository.findByUserIdOrderByCreatedAtDesc(saved.getId()).forEach(session -> {
                session.setRevokedAt(java.time.LocalDateTime.now());
                userSessionRepository.save(session);
            });
        }
        activityLogWriter.record("ADMIN_USER_STATUS_CHANGED", "USER", saved.getId(),
                Map.of("from", previousStatus, "to", status));
        return toResponse(saved);
    }

    @Transactional
    public void delete(Long userId) {
        User actor = adminAccessGuard.requireAdmin();
        if (actor.getId().equals(userId)) {
            throw new BusinessException("Bạn không thể xóa tài khoản đang đăng nhập.", HttpStatus.CONFLICT);
        }
        User user = getUser(userId);
        userSessionRepository.deleteByUserId(userId);
        emailOtpRepository.deleteByUserId(userId);
        resetTokenRepository.deleteByUserId(userId);

        // Keep the original owner ID for historical records. Re-registration creates a separate user.
        String alias = "deleted-" + UUID.randomUUID();
        user.setUsername(alias);
        user.setEmail(alias + "@example.invalid");
        user.setStudentCode(null);
        user.setFullName("Tài khoản đã xóa");
        user.setPhone(null);
        user.setGender(null);
        user.setAddress(null);
        user.setAvatarUrl(null);
        user.setPasswordHash("!");
        user.setEmailVerifiedAt(null);
        user.setAccountStatus("DELETED");
        user.setLockedAt(LocalDateTime.now());
        userRepository.save(user);
        activityLogWriter.record(actor, "ADMIN_USER_DELETED", "USER", userId,
                Map.of("roleCode", user.getRole().getCode()));
    }

    private boolean contains(String value, String query) {
        return value != null && value.toLowerCase().contains(query);
    }

    private User getUser(Long id) {
        return userRepository.findById(id)
                .filter(user -> !"DELETED".equals(user.getAccountStatus()))
                .orElseThrow(() -> new BusinessException("Không tìm thấy tài khoản.", HttpStatus.NOT_FOUND));
    }

    private AdminUserDtos.UserResponse toResponse(User user) {
        return new AdminUserDtos.UserResponse(
                user.getId(), user.getStudentCode(), user.getUsername(), user.getFullName(),
                user.getEmail(), user.getPhone(),
                user.getRole() == null ? null : user.getRole().getCode(),
                user.getRole() == null ? null : user.getRole().getName(),
                user.getAccountStatus(), user.getEmailVerifiedAt() != null,
                user.getEmailVerifiedAt() == null && userRepository.adminApprovals(user.getId(), user.getEmail()) > 0,
                user.getCreatedAt() == null ? null : user.getCreatedAt().toString());
    }
}
