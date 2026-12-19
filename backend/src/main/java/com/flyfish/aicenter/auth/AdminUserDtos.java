package com.flyfish.aicenter.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 超级管理员创建普通用户（对应 PRD 管理员）。 */
public final class AdminUserDtos {

    private AdminUserDtos() {
    }

    public record CreateUserRequest(
            @NotBlank(message = "用户ID不得为空")
            @Pattern(regexp = "^[A-Za-z0-9_-]{4,32}$", message = "用户ID必须为 4 到 32 位字母、数字、下划线或连字符")
            String userId,
            @Size(max = 64, message = "显示名称最长 64 字") String displayName) {
    }

    public record UserView(String userId, String username, String displayName, String role, boolean enabled, String createdAt) {
    }
}
