package com.flyfish.aicenter.provider;

import java.util.Map;

/**
 * 一次带工具定义的模型调用结果。失败不抛异常，由结果描述原因。
 * timedOut 只在调用超时时为 true；其余失败（上游非 2xx、无工具调用、参数非法等）归为模型调用失败。
 */
public record ToolChatOutcome(
        boolean success,
        Integer httpStatus,
        long latencyMs,
        boolean timedOut,
        String toolName,
        Map<String, Object> arguments,
        String error,
        Integer promptTokens,
        Integer completionTokens,
        Integer totalTokens) {

    public static ToolChatOutcome failure(Integer httpStatus, long latencyMs, boolean timedOut, String error) {
        return new ToolChatOutcome(false, httpStatus, latencyMs, timedOut, null, null, error, null, null, null);
    }

    public static ToolChatOutcome failure(Integer httpStatus, long latencyMs, boolean timedOut, String error,
                                          Integer promptTokens, Integer completionTokens, Integer totalTokens) {
        return new ToolChatOutcome(false, httpStatus, latencyMs, timedOut, null, null, error,
                promptTokens, completionTokens, totalTokens);
    }

    public static ToolChatOutcome success(Integer httpStatus, long latencyMs,
                                          String toolName, Map<String, Object> arguments) {
        return success(httpStatus, latencyMs, toolName, arguments, null, null, null);
    }

    public static ToolChatOutcome success(Integer httpStatus, long latencyMs,
                                          String toolName, Map<String, Object> arguments,
                                          Integer promptTokens, Integer completionTokens, Integer totalTokens) {
        return new ToolChatOutcome(true, httpStatus, latencyMs, false, toolName, arguments, null,
                promptTokens, completionTokens, totalTokens);
    }
}
