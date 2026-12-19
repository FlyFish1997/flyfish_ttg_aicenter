package com.flyfish.aicenter.worldview;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public final class WorldviewDtos {

    private WorldviewDtos() {
    }

    /** PRD 同步请求（PRD 侧按此形状调用 /api/integration/worldviews/sync）。 */
    public record SyncWorldviewRequest(
            @Size(max = 32) String worldviewId,
            @NotBlank(message = "来源世界观ID不得为空") @Size(max = 32) String externalId,
            @NotBlank(message = "归属维度不得为空") @Size(max = 100) String dimension,
            @NotBlank(message = "世界观名称不得为空") @Size(max = 200) String name,
            @Size(max = 20000, message = "正文最长 20000 字") String content) {
    }

    public record SyncResult(String worldviewId, boolean created, String name, String dimension, String externalId, String updatedAt) {
    }

    public record PersonaBrief(String personaId, String name, String title, boolean enabled) {
    }

    public record WorldviewView(
            String worldviewId, String name, String content, String dimension, String ownerUserId,
            String externalId, long personaCount, List<PersonaBrief> personas, String createdAt, String updatedAt) {
    }
}
