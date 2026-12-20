package com.flyfish.aicenter.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 决策调用专属配置。模型超时默认 50 秒，独立于模型服务自身用于连通性测试的 timeoutMs。
 */
@Component
@ConfigurationProperties(prefix = "app.decision")
public class DecisionProperties {

    /** 调模型超时毫秒数。默认 50000；必须小于 PRD 请求超时（默认 60 秒）。 */
    private long timeoutMs = 50_000L;

    public long getTimeoutMs() { return timeoutMs; }
    public void setTimeoutMs(long timeoutMs) { this.timeoutMs = timeoutMs; }
}
