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

    public record LoginView(String token, String username, String expiresAt) {
    }

    public record MeView(String username) {
    }
}
