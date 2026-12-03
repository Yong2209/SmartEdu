package com.smartedu.common.security;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.modules.user_management.entity.User;

@Component
public class StudentAccessGuard {

    public User requireStudent(User user) {
        if (user == null || user.getRole() == null || !"STUDENT".equalsIgnoreCase(user.getRole().getCode())) {
            throw new BusinessException("Chức năng này chỉ dành cho tài khoản sinh viên.", HttpStatus.FORBIDDEN);
        }
        return user;
    }
}
