package com.flyfish.aicenter.persona;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 人格库只读视图与 PRD 同步请求。人格由 PRD 推送并在 AI 中心挂靠一个世界观。
 */
public final class PersonaDtos {

    private PersonaDtos() {
    }

    public record SyncPersonaRequest(
            @Size(max = 32) String personaId,
            @NotBlank(message = "来源人格ID不得为空") @Size(max = 32) String externalId,
            @NotBlank(message = "所属世界观ID不得为空") @Size(max = 32) String worldviewId,
            @NotBlank(message = "人格名称不得为空") @Size(max = 64) String name,
            @Size(max = 100) String title,
            @Size(max = 2000) String description,
            @Size(max = 20000) String systemPrompt,
            @Size(max = 500) String tags,
            Boolean enabled) {
    }

    public record SyncPersonaResult(String personaId, String worldviewId, String externalId, boolean created, String updatedAt) {
    }

    public record PersonaView(
            String personaId, String worldviewId, String worldviewName,
            String name, String title, String description, String systemPrompt,
            String tags, boolean enabled, String createdAt, String updatedAt) {
    }
}
