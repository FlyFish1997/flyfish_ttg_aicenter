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

    /**
     * 用户视图 + 该用户累计模型调用统计 + 管理员设置的额度。
     * callLimit / tokenLimit 为 null 表示不限；统计口径见 UsageService。
     */
    public record UserView(String userId, String username, String displayName, String role, boolean enabled,
                           String createdAt,
                           long callCount, long promptTokens, long completionTokens, long totalTokens,
                           Integer callLimit, Integer tokenLimit) {
    }

    /** 设置用户额度：字段缺省或 null = 不限；非负整数；0 表示不允许继续调用。 */
    public record QuotaRequest(Integer callLimit, Integer tokenLimit) {
    }
}
