package com.flyfish.aicenter.persona;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 人格库接口的请求与视图。
 */
public final class PersonaDtos {

    private PersonaDtos() {
    }

    public record PersonaRequest(
            @NotBlank(message = "人格名称不得为空") @Size(max = 64, message = "人格名称最长 64 字") String name,
            @Size(max = 100, message = "身份最长 100 字") String title,
            @Size(max = 2000, message = "说明最长 2000 字") String description,
            @Size(max = 20000, message = "系统提示词最长 20000 字") String systemPrompt,
            @Size(max = 500, message = "标签最长 500 字") String tags,
            Boolean enabled) {
    }

    public record PersonaView(
            String personaId, String name, String title, String description, String systemPrompt,
            String tags, boolean enabled, String createdAt, String updatedAt) {
    }
}
