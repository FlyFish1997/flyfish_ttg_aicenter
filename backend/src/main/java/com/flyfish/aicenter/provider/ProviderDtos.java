package com.flyfish.aicenter.provider;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 模型服务接口的请求与视图。ProviderView 永不包含 API 密钥明文。
 */
public final class ProviderDtos {

    private ProviderDtos() {
    }

    public record ProviderRequest(
            @NotBlank(message = "名称不得为空") @Size(max = 64, message = "名称最长 64 字") String name,
            @NotBlank(message = "服务类型不得为空") @Size(max = 32, message = "服务类型过长") String providerType,
            @NotBlank(message = "地址不得为空") @Size(max = 512, message = "地址最长 512 字")
            @Pattern(regexp = "^https?://.+", message = "地址必须以 http:// 或 https:// 开头") String baseUrl,
            @Size(max = 512, message = "API 密钥最长 512 字") String apiKey,
            @NotBlank(message = "模型名称不得为空") @Size(max = 128, message = "模型名称最长 128 字") String modelName,
            @Min(value = 1000, message = "超时不得小于 1000 毫秒")
            @Max(value = 120000, message = "超时不得大于 120000 毫秒") Integer timeoutMs,
            Boolean enabled,
            Boolean decisionDefault,
            Boolean ruleQaDefault,
            @Size(max = 500, message = "备注最长 500 字") String remark) {
    }

    public record ProviderView(
            String providerId, String name, String providerType, String baseUrl, String modelName,
            int timeoutMs, boolean enabled, boolean decisionDefault, boolean ruleQaDefault, String remark, boolean hasApiKey,
            String createdAt, String updatedAt) {
    }

    public record TestResult(
            boolean success, long latencyMs, Integer httpStatus, String reply, String error,
            String logId, String testedAt) {
    }
}
