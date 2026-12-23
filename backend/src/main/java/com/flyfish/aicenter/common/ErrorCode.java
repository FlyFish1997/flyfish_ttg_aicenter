package com.flyfish.aicenter.common;

/**
 * 管理端业务码。与 HTTP 状态码配合使用，口径见 docs/接口契约.md §1。
 */
public final class ErrorCode {

    public static final int PARAM_INVALID = 40000;
    public static final int UNAUTHORIZED = 40100;
    public static final int BAD_CREDENTIALS = 40101;
    public static final int FORBIDDEN = 40300;
    public static final int NOT_FOUND = 40400;
    public static final int CONFLICT = 40900;
    /** 用户累计调用次数或 Token 用量达到管理员设置的额度。 */
    public static final int QUOTA_EXCEEDED = 42900;
    public static final int INTERNAL = 50000;
    /** 模型调用：服务不可用、调用失败、上游非 2xx，或模型输出不符合协议（决策调用还含没有可解析的工具调用）。 */
    public static final int MODEL_FAILED = 50200;
    /** 模型调用：aicenter 调用模型超时。 */
    public static final int MODEL_TIMEOUT = 50400;
    /** 规则问答默认模型未配置（无已启用且被标记的服务）或默认模型 API 密钥无法解密。 */
    public static final int NOT_CONFIGURED = 50300;

    private ErrorCode() {
    }
}
