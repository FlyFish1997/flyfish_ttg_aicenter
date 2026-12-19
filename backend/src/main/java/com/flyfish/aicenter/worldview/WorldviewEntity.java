package com.flyfish.aicenter.worldview;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** 世界观。名下可挂多个人格；人格只能挂靠一个世界观。 */
@Entity
@Table(name = "t_worldview")
public class WorldviewEntity {

    @Id
    @Column(name = "worldview_id", length = 32)
    private String worldviewId;

    @Column(name = "name", length = 200, nullable = false)
    private String name;

    @Column(name = "content", length = 20000)
    private String content;

    @Column(name = "owner_user_id", length = 32, nullable = false)
    private String ownerUserId;

    @Column(name = "dimension", length = 100, nullable = false)
    private String dimension;

    @Column(name = "external_id", length = 32)
    private String externalId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public String getWorldviewId() { return worldviewId; }
    public void setWorldviewId(String worldviewId) { this.worldviewId = worldviewId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getOwnerUserId() { return ownerUserId; }
    public void setOwnerUserId(String ownerUserId) { this.ownerUserId = ownerUserId; }
    public String getDimension() { return dimension; }
    public void setDimension(String dimension) { this.dimension = dimension; }
    public String getExternalId() { return externalId; }
    public void setExternalId(String externalId) { this.externalId = externalId; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
