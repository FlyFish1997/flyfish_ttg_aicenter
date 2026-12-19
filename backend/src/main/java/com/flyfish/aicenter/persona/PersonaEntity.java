package com.flyfish.aicenter.persona;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 人格。AI 中心自己持有的人格资产：身份、说明、系统提示词与标签。
 */
@Entity
@Table(name = "t_persona")
public class PersonaEntity {

    @Id
    @Column(name = "persona_id", length = 32)
    private String personaId;

    /** 所属世界观；应用层必填，一个人格只能挂靠一个世界观。 */
    @Column(name = "worldview_id", length = 32)
    private String worldviewId;

    /** 来源系统人格ID（PRD），用于同步幂等；AI 中心不手工创建人格。 */
    @Column(name = "external_id", length = 32)
    private String externalId;

    @Column(name = "name", length = 64, nullable = false)
    private String name;

    @Column(name = "title", length = 100)
    private String title;

    @Column(name = "description", length = 2000)
    private String description;

    @Column(name = "system_prompt", length = 20000)
    private String systemPrompt;

    @Column(name = "tags", length = 500)
    private String tags;

    /** 数据库列是整型 1/0（ctdtutil 的 H2 类型集合不含 boolean），对 Java 层仍暴露布尔语义。 */
    @Column(name = "enabled", nullable = false)
    private int enabled;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public String getPersonaId() { return personaId; }
    public void setPersonaId(String personaId) { this.personaId = personaId; }
    public String getWorldviewId() { return worldviewId; }
    public void setWorldviewId(String worldviewId) { this.worldviewId = worldviewId; }
    public String getExternalId() { return externalId; }
    public void setExternalId(String externalId) { this.externalId = externalId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getSystemPrompt() { return systemPrompt; }
    public void setSystemPrompt(String systemPrompt) { this.systemPrompt = systemPrompt; }
    public String getTags() { return tags; }
    public void setTags(String tags) { this.tags = tags; }
    public boolean isEnabled() { return enabled == 1; }
    public void setEnabled(boolean enabled) { this.enabled = enabled ? 1 : 0; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
