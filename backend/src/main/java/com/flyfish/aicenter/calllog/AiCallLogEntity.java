package com.flyfish.aicenter.calllog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 模型调用日志。providerName / modelName 为调用当时的快照，删除 Provider 后仍可追溯。
 */
@Entity
@Table(name = "t_ai_call_log")
public class AiCallLogEntity {

    @Id
    @Column(name = "log_id", length = 32)
    private String logId;

    @Column(name = "provider_id", length = 32)
    private String providerId;

    @Column(name = "provider_name", length = 64)
    private String providerName;

    @Column(name = "scene", length = 32, nullable = false)
    private String scene;

    @Column(name = "model_name", length = 128)
    private String modelName;

    /** 调用归属用户；升级前历史记录为空。 */
    @Column(name = "user_id", length = 32)
    private String userId;

    @Column(name = "request_id", length = 64)
    private String requestId;

    @Column(name = "campaign_id", length = 64)
    private String campaignId;

    @Column(name = "persona_id", length = 32)
    private String personaId;

    @Column(name = "tool_name", length = 64)
    private String toolName;

    /** 数据库列是整型 1/0（ctdtutil 的 H2 类型集合不含 boolean），对 Java 层仍暴露布尔语义。 */
    @Column(name = "success", nullable = false)
    private int success;

    /** 列类型为 ctdtutil 的整型（H2 int）；调用超时上限 120000 毫秒，int 足够。 */
    @Column(name = "latency_ms")
    private Integer latencyMs;

    @Column(name = "http_status")
    private Integer httpStatus;

    /** 上游 usage 上报的 Token 数；未上报为空。 */
    @Column(name = "prompt_tokens")
    private Integer promptTokens;

    @Column(name = "completion_tokens")
    private Integer completionTokens;

    @Column(name = "total_tokens")
    private Integer totalTokens;

    @Column(name = "reply_preview", length = 1000)
    private String replyPreview;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public String getLogId() { return logId; }
    public void setLogId(String logId) { this.logId = logId; }
    public String getProviderId() { return providerId; }
    public void setProviderId(String providerId) { this.providerId = providerId; }
    public String getProviderName() { return providerName; }
    public void setProviderName(String providerName) { this.providerName = providerName; }
    public String getScene() { return scene; }
    public void setScene(String scene) { this.scene = scene; }
    public String getModelName() { return modelName; }
    public void setModelName(String modelName) { this.modelName = modelName; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getRequestId() { return requestId; }
    public void setRequestId(String requestId) { this.requestId = requestId; }
    public String getCampaignId() { return campaignId; }
    public void setCampaignId(String campaignId) { this.campaignId = campaignId; }
    public String getPersonaId() { return personaId; }
    public void setPersonaId(String personaId) { this.personaId = personaId; }
    public String getToolName() { return toolName; }
    public void setToolName(String toolName) { this.toolName = toolName; }
    public boolean isSuccess() { return success == 1; }
    public void setSuccess(boolean success) { this.success = success ? 1 : 0; }
    public Integer getLatencyMs() { return latencyMs; }
    public void setLatencyMs(Integer latencyMs) { this.latencyMs = latencyMs; }
    public Integer getHttpStatus() { return httpStatus; }
    public void setHttpStatus(Integer httpStatus) { this.httpStatus = httpStatus; }
    public Integer getPromptTokens() { return promptTokens; }
    public void setPromptTokens(Integer promptTokens) { this.promptTokens = promptTokens; }
    public Integer getCompletionTokens() { return completionTokens; }
    public void setCompletionTokens(Integer completionTokens) { this.completionTokens = completionTokens; }
    public Integer getTotalTokens() { return totalTokens; }
    public void setTotalTokens(Integer totalTokens) { this.totalTokens = totalTokens; }
    public String getReplyPreview() { return replyPreview; }
    public void setReplyPreview(String replyPreview) { this.replyPreview = replyPreview; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
