package com.flyfish.aicenter.common;

import org.springframework.http.HttpStatus;

/**
 * 可预期的业务失败。由 GlobalExceptionHandler 转成统一错误响应。
 */
public class BizException extends RuntimeException {

    private final int code;
    private final HttpStatus status;

    public BizException(int code, String message, HttpStatus status) {
        super(message);
        this.code = code;
        this.status = status;
    }

    public static BizException badRequest(String message) {
        return new BizException(ErrorCode.PARAM_INVALID, message, HttpStatus.BAD_REQUEST);
    }

    public static BizException notFound(String message) {
        return new BizException(ErrorCode.NOT_FOUND, message, HttpStatus.NOT_FOUND);
    }

    public static BizException conflict(String message) {
        return new BizException(ErrorCode.CONFLICT, message, HttpStatus.CONFLICT);
    }

    public static BizException unauthorized(int code, String message) {
        return new BizException(code, message, HttpStatus.UNAUTHORIZED);
    }

    public static BizException forbidden(String message) {
        return new BizException(ErrorCode.FORBIDDEN, message, HttpStatus.FORBIDDEN);
    }

    public static BizException tooManyRequests(String message) {
        return new BizException(ErrorCode.QUOTA_EXCEEDED, message, HttpStatus.TOO_MANY_REQUESTS);
    }

    public int code() {
        return code;
    }

    public HttpStatus status() {
        return status;
    }
}
