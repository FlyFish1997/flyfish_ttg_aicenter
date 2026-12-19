package com.flyfish.aicenter.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 管理端引导配置。全部来自配置项或环境变量，不写死在业务代码里。
 */
@Component
@ConfigurationProperties(prefix = "app.admin")
public class AdminProperties {

    /** 首次启动且库中无管理员时创建的账号。 */
    private String username = "admin";

    /** 初始密码。生产部署必须用环境变量 AICENTER_ADMIN_PASSWORD 覆盖。 */
    private String password = "admin123";

    /** 登录令牌有效期（小时）。 */
    private long tokenTtlHours = 12;

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public long getTokenTtlHours() { return tokenTtlHours; }
    public void setTokenTtlHours(long tokenTtlHours) { this.tokenTtlHours = tokenTtlHours; }
}
