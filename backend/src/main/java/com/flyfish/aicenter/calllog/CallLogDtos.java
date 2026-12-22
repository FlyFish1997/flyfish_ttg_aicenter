package com.flyfish.aicenter.calllog;

/**
 * 调用日志视图。字段口径见 docs/接口契约.md §6。
 */
public final class CallLogDtos {

    private CallLogDtos() {
    }

    public record CallLogView(
            String logId, String providerId, String providerName, String scene, String modelName,
            String userId, Integer promptTokens, Integer completionTokens, Integer totalTokens,
            String requestId, String campaignId, String personaId, String toolName,
            boolean success, Integer latencyMs, Integer httpStatus, String replyPreview, String errorMessage,
            String createdAt) {
    }
}
