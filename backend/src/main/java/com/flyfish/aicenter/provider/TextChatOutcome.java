package com.flyfish.aicenter.provider;

/**
 * 一次带独立超时的纯文本对话结果。失败不抛异常，由结果描述原因。
 * timedOut 只在调用超时时为 true；其余失败（上游非 2xx、响应格式错误等）归为模型调用失败。
 */
public record TextChatOutcome(
        boolean success,
        Integer httpStatus,
        long latencyMs,
        boolean timedOut,
        String content,
        String error,
        Integer promptTokens,
        Integer completionTokens,
        Integer totalTokens) {

    public static TextChatOutcome failure(Integer httpStatus, long latencyMs, boolean timedOut, String error) {
        return new TextChatOutcome(false, httpStatus, latencyMs, timedOut, null, error, null, null, null);
    }

    public static TextChatOutcome failure(Integer httpStatus, long latencyMs, boolean timedOut, String error,
                                          Integer promptTokens, Integer completionTokens, Integer totalTokens) {
        return new TextChatOutcome(false, httpStatus, latencyMs, timedOut, null, error,
                promptTokens, completionTokens, totalTokens);
    }

    public static TextChatOutcome success(Integer httpStatus, long latencyMs, String content,
                                          Integer promptTokens, Integer completionTokens, Integer totalTokens) {
        return new TextChatOutcome(true, httpStatus, latencyMs, false, content, null,
                promptTokens, completionTokens, totalTokens);
    }
}
