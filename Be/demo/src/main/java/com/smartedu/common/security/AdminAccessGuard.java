package com.smartedu.common.security;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.modules.user_management.entity.User;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class AdminAccessGuard {

    private final CurrentUserResolver currentUserResolver;

    public User requireAdmin() {
        User user = currentUserResolver.requireCurrentUser();
        if (user.getRole() == null || !"ADMIN".equalsIgnoreCase(user.getRole().getCode())) {
            throw new BusinessException("Bạn không có quyền quản trị hệ thống.", HttpStatus.FORBIDDEN);
        }
        return user;
    }
}
