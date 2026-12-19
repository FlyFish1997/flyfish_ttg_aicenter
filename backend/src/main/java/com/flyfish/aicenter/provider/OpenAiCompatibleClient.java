package com.flyfish.aicenter.provider;

import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenAI 兼容协议的模型调用适配器（非流式）。只依赖 JDK HttpClient 与 Jackson。
 * 这里不记录日志、不读写数据库；日志与统计由 ProviderService 负责。
 */
@Component
public class OpenAiCompatibleClient {

    private static final int MAX_ERROR_BODY = 300;

    private final ObjectMapper objectMapper;

    public OpenAiCompatibleClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ChatResult chat(ModelProviderEntity provider, String apiKeyPlain, String userPrompt) {
        long started = System.nanoTime();
        String body;
        try {
            Map<String, Object> message = new LinkedHashMap<>();
            message.put("role", "user");
            message.put("content", userPrompt);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", provider.getModelName());
            payload.put("messages", List.of(message));
            payload.put("stream", false);
            body = objectMapper.writeValueAsString(payload);
        } catch (RuntimeException e) {
            return ChatResult.failure(null, elapsedMs(started), "请求体序列化失败：" + safeMessage(e));
        }

        HttpRequest.Builder builder;
        try {
            builder = HttpRequest.newBuilder()
                    .uri(URI.create(provider.getBaseUrl() + "/chat/completions"))
                    .timeout(Duration.ofMillis(provider.getTimeoutMs()))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
        } catch (IllegalArgumentException e) {
            return ChatResult.failure(null, elapsedMs(started), "服务地址不合法：" + safeMessage(e));
        }
        if (apiKeyPlain != null && !apiKeyPlain.isBlank()) {
            builder.header("Authorization", "Bearer " + apiKeyPlain);
        }

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.min(provider.getTimeoutMs(), 5000L)))
                .build();
        HttpResponse<String> response;
        try {
            response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        } catch (HttpTimeoutException e) {
            return ChatResult.failure(null, elapsedMs(started), "调用超时（" + provider.getTimeoutMs() + " ms）");
        } catch (IOException e) {
            return ChatResult.failure(null, elapsedMs(started), "连接失败：" + safeMessage(e));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ChatResult.failure(null, elapsedMs(started), "调用被中断");
        } catch (RuntimeException e) {
            return ChatResult.failure(null, elapsedMs(started), "调用异常：" + safeMessage(e));
        }

        long latency = elapsedMs(started);
        int status = response.statusCode();
        String responseBody = response.body() == null ? "" : response.body();
        if (status / 100 != 2) {
            return ChatResult.failure(status, latency,
                    "上游返回 HTTP " + status + "：" + truncate(responseBody.replaceAll("\\s+", " ").trim(), MAX_ERROR_BODY));
        }
        try {
            Object parsed = objectMapper.readValue(responseBody, Object.class);
            if (parsed instanceof Map<?, ?> root
                    && root.get("choices") instanceof List<?> choices
                    && !choices.isEmpty()
                    && choices.get(0) instanceof Map<?, ?> first
                    && first.get("message") instanceof Map<?, ?> message
                    && message.get("content") instanceof String content) {
                return new ChatResult(true, status, latency, content, null);
            }
            return ChatResult.failure(status, latency, "响应缺少 choices[0].message.content");
        } catch (RuntimeException e) {
            return ChatResult.failure(status, latency, "响应不是合法 JSON：" + safeMessage(e));
        }
    }

    private static long elapsedMs(long startedNanos) {
        return Math.max(0L, (System.nanoTime() - startedNanos) / 1_000_000L);
    }

    private static String safeMessage(Throwable e) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : truncate(message, 200);
    }

    static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
