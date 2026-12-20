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

    /**
     * 决策专用调用：带 tools 发起非流式对话，取第一个工具调用的名称与 JSON 对象参数。
     * 超时由调用方传入的 timeoutMs 控制（与模型服务用于连通性测试的 timeoutMs 相互独立）。
     */
    public ToolChatOutcome chatWithTools(ModelProviderEntity provider, String apiKeyPlain, String userPrompt,
                                         List<Map<String, Object>> tools, long timeoutMs) {
        long started = System.nanoTime();
        long effectiveTimeout = Math.max(1L, timeoutMs);
        String body;
        try {
            Map<String, Object> message = new LinkedHashMap<>();
            message.put("role", "user");
            message.put("content", userPrompt);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", provider.getModelName());
            payload.put("messages", List.of(message));
            // 按 PRD 给出的定义原样转交，不增删工具、不改写参数结构。
            payload.put("tools", tools);
            payload.put("stream", false);
            body = objectMapper.writeValueAsString(payload);
        } catch (RuntimeException e) {
            return ToolChatOutcome.failure(null, elapsedMs(started), false,
                    "请求体序列化失败：" + safeMessage(e));
        }

        HttpRequest.Builder builder;
        try {
            builder = HttpRequest.newBuilder()
                    .uri(URI.create(provider.getBaseUrl() + "/chat/completions"))
                    .timeout(Duration.ofMillis(effectiveTimeout))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
        } catch (IllegalArgumentException e) {
            return ToolChatOutcome.failure(null, elapsedMs(started), false,
                    "服务地址不合法：" + safeMessage(e));
        }
        if (apiKeyPlain != null && !apiKeyPlain.isBlank()) {
            builder.header("Authorization", "Bearer " + apiKeyPlain);
        }

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.min(effectiveTimeout, 5000L)))
                .build();
        HttpResponse<String> response;
        try {
            response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        } catch (HttpTimeoutException e) {
            return ToolChatOutcome.failure(null, elapsedMs(started), true,
                    "调用模型超时（" + effectiveTimeout + " ms）");
        } catch (IOException e) {
            return ToolChatOutcome.failure(null, elapsedMs(started), false, "连接失败：" + safeMessage(e));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ToolChatOutcome.failure(null, elapsedMs(started), false, "调用被中断");
        } catch (RuntimeException e) {
            return ToolChatOutcome.failure(null, elapsedMs(started), false, "调用异常：" + safeMessage(e));
        }

        long latency = elapsedMs(started);
        int status = response.statusCode();
        String responseBody = response.body() == null ? "" : response.body();
        if (status / 100 != 2) {
            return ToolChatOutcome.failure(status, latency, false,
                    "上游返回 HTTP " + status + "："
                            + truncate(responseBody.replaceAll("\\s+", " ").trim(), MAX_ERROR_BODY));
        }

        Object parsed;
        try {
            parsed = objectMapper.readValue(responseBody, Object.class);
        } catch (RuntimeException e) {
            return ToolChatOutcome.failure(status, latency, false, "响应不是合法 JSON：" + safeMessage(e));
        }
        if (!(parsed instanceof Map<?, ?> root)
                || !(root.get("choices") instanceof List<?> choices)
                || choices.isEmpty()
                || !(choices.get(0) instanceof Map<?, ?> first)
                || !(first.get("message") instanceof Map<?, ?> message)) {
            return ToolChatOutcome.failure(status, latency, false, "模型没有返回可解析的工具调用");
        }
        Object rawToolCalls = message.get("tool_calls");
        if (!(rawToolCalls instanceof List<?> toolCalls) || toolCalls.isEmpty()
                || !(toolCalls.get(0) instanceof Map<?, ?> call)
                || !(call.get("function") instanceof Map<?, ?> function)) {
            return ToolChatOutcome.failure(status, latency, false, "模型没有返回可解析的工具调用");
        }
        String toolName = function.get("name") instanceof String s && !s.isBlank() ? s : null;
        if (toolName == null) {
            return ToolChatOutcome.failure(status, latency, false, "工具调用缺少 function.name");
        }
        Object rawArguments = function.get("arguments");
        Map<String, Object> arguments;
        if (rawArguments instanceof String argumentJson) {
            Object argumentValue;
            try {
                argumentValue = objectMapper.readValue(argumentJson, Object.class);
            } catch (RuntimeException e) {
                return ToolChatOutcome.failure(status, latency, false, "工具调用参数不是合法 JSON");
            }
            if (!(argumentValue instanceof Map<?, ?> argumentMap)) {
                return ToolChatOutcome.failure(status, latency, false, "工具调用参数不是 JSON 对象");
            }
            arguments = toStringKeyedMap(argumentMap);
        } else if (rawArguments instanceof Map<?, ?> argumentMap) {
            arguments = toStringKeyedMap(argumentMap);
        } else {
            return ToolChatOutcome.failure(status, latency, false, "工具调用缺少 JSON 对象参数");
        }
        return ToolChatOutcome.success(status, latency, toolName, arguments);
    }

    private static Map<String, Object> toStringKeyedMap(Map<?, ?> raw) {
        Map<String, Object> copy = new LinkedHashMap<>();
        raw.forEach((key, value) -> copy.put(String.valueOf(key), value));
        return copy;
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
