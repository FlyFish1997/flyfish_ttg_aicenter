package com.flyfish.aicenter.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 用户鉴权令牌接口视图。明文只出现在创建响应中一次。 */
public final class ApiTokenDtos {

    private ApiTokenDtos() {
    }

    public record CreateTokenRequest(@NotBlank(message = "用途名称不得为空") @Size(max = 64, message = "用途名称最长 64 字") String name) {
    }

    public record TokenCreatedView(String tokenId, String name, String token, String createdAt) {
    }

    public record TokenView(String tokenId, String name, String createdAt, String lastUsedAt) {
    }
}
