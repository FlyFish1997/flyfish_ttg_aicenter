package com.flyfish.aicenter.provider;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 模型服务端点。apiKeyCipher 只存密文。
 */
@Entity
@Table(name = "t_model_provider")
public class ModelProviderEntity {

    @Id
    @Column(name = "provider_id", length = 32)
    private String providerId;

    @Column(name = "name", length = 64, nullable = false)
    private String name;

    @Column(name = "provider_type", length = 32, nullable = false)
    private String providerType;

    @Column(name = "base_url", length = 512, nullable = false)
    private String baseUrl;

    @Column(name = "api_key_cipher", length = 1024)
    private String apiKeyCipher;

    @Column(name = "model_name", length = 128, nullable = false)
    private String modelName;

    @Column(name = "timeout_ms", nullable = false)
    private int timeoutMs;

    /** 数据库列是整型 1/0（ctdtutil 的 H2 类型集合不含 boolean），对 Java 层仍暴露布尔语义。 */
    @Column(name = "enabled", nullable = false)
    private int enabled;

    /** 是否被管理员标记为决策默认模型。同一时刻至多一条；只有已启用的服务可以被标记。 */
    @Column(name = "decision_default", nullable = false)
    private int decisionDefault;

    /** 是否被管理员标记为规则问答默认模型。与决策默认标记相互独立；同一时刻至多一条，只有已启用的服务可以被标记。 */
    @Column(name = "rule_qa_default", nullable = false)
    private int ruleQaDefault;

    @Column(name = "remark", length = 500)
    private String remark;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public String getProviderId() { return providerId; }
    public void setProviderId(String providerId) { this.providerId = providerId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getProviderType() { return providerType; }
    public void setProviderType(String providerType) { this.providerType = providerType; }
    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
    public String getApiKeyCipher() { return apiKeyCipher; }
    public void setApiKeyCipher(String apiKeyCipher) { this.apiKeyCipher = apiKeyCipher; }
    public String getModelName() { return modelName; }
    public void setModelName(String modelName) { this.modelName = modelName; }
    public int getTimeoutMs() { return timeoutMs; }
    public void setTimeoutMs(int timeoutMs) { this.timeoutMs = timeoutMs; }
    public boolean isEnabled() { return enabled == 1; }
    public void setEnabled(boolean enabled) { this.enabled = enabled ? 1 : 0; }
    public boolean isDecisionDefault() { return decisionDefault == 1; }
    public void setDecisionDefault(boolean decisionDefault) { this.decisionDefault = decisionDefault ? 1 : 0; }
    public boolean isRuleQaDefault() { return ruleQaDefault == 1; }
    public void setRuleQaDefault(boolean ruleQaDefault) { this.ruleQaDefault = ruleQaDefault ? 1 : 0; }
    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
