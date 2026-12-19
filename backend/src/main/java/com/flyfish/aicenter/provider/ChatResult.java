package com.flyfish.aicenter.provider;

/**
 * 一次非流式模型调用的结果。失败不抛异常，用 success=false 与 error 描述。
 */
public record ChatResult(boolean success, Integer httpStatus, long latencyMs, String reply, String error) {

    public static ChatResult failure(Integer httpStatus, long latencyMs, String error) {
        return new ChatResult(false, httpStatus, latencyMs, null, error);
    }
}
