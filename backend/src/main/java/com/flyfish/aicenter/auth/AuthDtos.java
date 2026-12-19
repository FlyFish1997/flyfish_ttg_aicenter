package com.flyfish.aicenter.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 鉴权接口的请求与视图。
 */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record LoginRequest(
            @NotBlank(message = "用户名不得为空") @Size(max = 64, message = "用户名过长") String username,
            @NotBlank(message = "密码不得为空") @Size(max = 128, message = "密码过长") String password) {
    }

    public record LoginView(String token, String userId, String username, String displayName, String role, String expiresAt) {
    }

    public record MeView(String userId, String username, String displayName, String role) {
    }

    public record ChangePasswordRequest(
            @NotBlank(message = "原密码不得为空") @Size(max = 128) String oldPassword,
            @NotBlank(message = "新密码不得为空") @Size(min = 8, max = 128, message = "新密码长度必须为 8 到 128 位") String newPassword) {
    }
}
