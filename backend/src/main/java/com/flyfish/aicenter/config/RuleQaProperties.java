package com.flyfish.aicenter.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 规则问答调用专属配置。模型超时默认 30 秒，独立于决策超时与模型服务自身用于连通性测试的 timeoutMs。
 */
@Component
@ConfigurationProperties(prefix = "app.rule-qa")
public class RuleQaProperties {

    /** 调模型超时毫秒数。默认 30000；必须小于 PRD 请求超时（默认 35 秒）。 */
    private long timeoutMs = 30_000L;

    public long getTimeoutMs() { return timeoutMs; }
    public void setTimeoutMs(long timeoutMs) { this.timeoutMs = timeoutMs; }
}
