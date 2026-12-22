package com.flyfish.aicenter.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "t_admin_user")
public class AdminUserEntity {

    @Id
    @Column(name = "user_id", length = 32)
    private String userId;

    @Column(name = "username", length = 64, nullable = false)
    private String username;

    @Column(name = "password_hash", length = 100, nullable = false)
    private String passwordHash;

    @Column(name = "display_name", length = 64)
    private String displayName;

    @Column(name = "role", length = 16)
    private String role;

    /** 数据库列是整型 1/0（ctdtutil 的 H2 类型集合不含 boolean），对 Java 层仍暴露布尔语义。 */
    @Column(name = "enabled", nullable = false)
    private int enabled;

    /** 累计调用次数上限；null = 不限。 */
    @Column(name = "call_limit")
    private Integer callLimit;

    /** 累计 Token 用量上限；null = 不限。 */
    @Column(name = "token_limit")
    private Integer tokenLimit;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public boolean isEnabled() { return enabled == 1; }
    public void setEnabled(boolean enabled) { this.enabled = enabled ? 1 : 0; }
    public Integer getCallLimit() { return callLimit; }
    public void setCallLimit(Integer callLimit) { this.callLimit = callLimit; }
    public Integer getTokenLimit() { return tokenLimit; }
    public void setTokenLimit(Integer tokenLimit) { this.tokenLimit = tokenLimit; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
