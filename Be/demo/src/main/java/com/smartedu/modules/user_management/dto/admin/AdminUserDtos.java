package com.smartedu.modules.user_management.dto.admin;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AdminUserDtos {

    private AdminUserDtos() {
    }

    public record UserResponse(
            Long id,
            String studentCode,
            String username,
            String fullName,
            String email,
            String phone,
            String roleCode,
            String roleName,
            String accountStatus,
            Boolean emailVerified,
            boolean adminApproved,
            String createdAt
    ) {
    }

    public record RoleResponse(Long id, String code, String name) {
    }

    public record CreateRequest(
            @NotBlank @Size(max = 150) String fullName,
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(max = 100) String username,
            @Size(max = 30) String studentCode,
            @NotBlank @Size(min = 8, max = 100) String password,
            @NotBlank String roleCode
    ) {
    }

    public record UpdateRequest(
            @NotBlank @Size(max = 150) String fullName,
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(max = 100) String username,
            @Size(max = 30) String studentCode
    ) {
    }

    public record ChangeRoleRequest(
            @NotBlank String roleCode
    ) {
    }

    public record AccountStatusRequest(
            @NotBlank String status
    ) {
    }
}
