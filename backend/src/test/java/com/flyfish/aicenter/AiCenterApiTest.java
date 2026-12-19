package com.flyfish.aicenter;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 真实 HTTP 集成测试：随机端口、真实 Spring Security 过滤器链、内存 H2、真实 JDBC 校验落库结果。
 * 模型连通性用本机 JDK HttpServer 做上游桩，不访问外网。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:aicenter-api-test;DB_CLOSE_DELAY=-1",
        "app.admin.username=admin",
        "app.admin.password=admin123",
        "app.security.field-key=test-field-key-for-aicenter-0123456789abcdef"
})
class AiCenterApiTest {

    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbc;

    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void cleanBusinessTables() {
        jdbc.update("delete from t_admin_token");
        jdbc.update("delete from t_ai_call_log");
        jdbc.update("delete from t_model_provider");
        jdbc.update("delete from t_persona");
    }

    // ============================================================ 鉴权

    @Test
    void anonymousIsRejectedAndLoginTokenWorksUntilLogout() throws Exception {
        HttpResponse<String> health = send("GET", "/api/health", null, null);
        assertThat(health.statusCode()).isEqualTo(200);
        assertThat(data(health).get("status")).isEqualTo("UP");

        HttpResponse<String> anonymous = send("GET", "/api/providers", null, null);
        assertThat(anonymous.statusCode()).isEqualTo(401);
        assertThat(json(anonymous).get("code")).isEqualTo(40100);

        HttpResponse<String> wrongPassword = send("POST", "/api/auth/login", null,
                Map.of("username", "admin", "password", "wrong-pass"));
        assertThat(wrongPassword.statusCode()).isEqualTo(401);
        assertThat(json(wrongPassword).get("code")).isEqualTo(40101);

        String token = login();
        assertThat(token).matches("[0-9a-f]{64}");

        HttpResponse<String> me = send("GET", "/api/auth/me", token, null);
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(data(me).get("username")).isEqualTo("admin");

        Integer plainStored = jdbc.queryForObject(
                "select count(*) from t_admin_token where token_hash = ?", Integer.class, token);
        assertThat(plainStored).isZero();
        Integer hashRows = jdbc.queryForObject(
                "select count(*) from t_admin_token where token_hash = ?", Integer.class,
                com.flyfish.aicenter.auth.TokenHasher.sha256Hex(token));
        assertThat(hashRows).isEqualTo(1);

        HttpResponse<String> logout = send("POST", "/api/auth/logout", token, null);
        assertThat(logout.statusCode()).isEqualTo(200);
        HttpResponse<String> afterLogout = send("GET", "/api/auth/me", token, null);
        assertThat(afterLogout.statusCode()).isEqualTo(401);
        assertThat(json(afterLogout).get("code")).isEqualTo(40100);
    }

    // ============================================================ 模型服务

    @Test
    void providerCrudKeepsApiKeyEncryptedAndMasked() throws Exception {
        String token = login();
        Map<String, Object> create = providerBody("Local Qwen", "http://127.0.0.1:11434/v1/", "sk-secret-12345678");
        HttpResponse<String> created = send("POST", "/api/providers", token, create);
        assertThat(created.statusCode()).isEqualTo(200);
        Map<String, Object> view = data(created);
        String providerId = (String) view.get("providerId");
        assertThat(providerId).hasSize(32);
        assertThat(view.get("baseUrl")).isEqualTo("http://127.0.0.1:11434/v1");
        assertThat(view.get("hasApiKey")).isEqualTo(true);
        assertThat(view).doesNotContainKey("apiKeyMasked");
        assertThat(created.body()).doesNotContain("sk-secret-12345678").doesNotContain("5678").doesNotContain("****");

        String cipher = jdbc.queryForObject(
                "select api_key_cipher from t_model_provider where provider_id = ?", String.class, providerId);
        assertThat(cipher).isNotBlank().doesNotContain("sk-secret-12345678").isNotEqualTo("sk-secret-12345678");

        HttpResponse<String> duplicate = send("POST", "/api/providers", token,
                providerBody("local qwen", "http://127.0.0.1:11435/v1", "sk-another-key"));
        assertThat(duplicate.statusCode()).isEqualTo(409);
        assertThat(json(duplicate).get("code")).isEqualTo(40900);

        Map<String, Object> update = providerBody("Local Qwen", "http://127.0.0.1:11434/v1", "");
        update.put("modelName", "qwen-plus");
        update.put("timeoutMs", 9000);
        HttpResponse<String> updated = send("PUT", "/api/providers/" + providerId, token, update);
        assertThat(updated.statusCode()).isEqualTo(200);
        Map<String, Object> updatedView = data(updated);
        assertThat(updatedView.get("modelName")).isEqualTo("qwen-plus");
        assertThat(updatedView.get("timeoutMs")).isEqualTo(9000);
        assertThat(updatedView.get("hasApiKey")).isEqualTo(true);
        assertThat(updatedView).doesNotContainKey("apiKeyMasked");
        assertThat(updated.body()).doesNotContain("sk-secret-12345678").doesNotContain("5678");
        String cipherAfterBlankKey = jdbc.queryForObject(
                "select api_key_cipher from t_model_provider where provider_id = ?", String.class, providerId);
        assertThat(cipherAfterBlankKey).isEqualTo(cipher);

        update.put("apiKey", "sk-new-key-abcd9999");
        HttpResponse<String> rotated = send("PUT", "/api/providers/" + providerId, token, update);
        assertThat(data(rotated).get("hasApiKey")).isEqualTo(true);
        assertThat(data(rotated)).doesNotContainKey("apiKeyMasked");
        assertThat(rotated.body()).doesNotContain("sk-new-key-abcd9999").doesNotContain("9999").doesNotContain("****");

        HttpResponse<String> list = send("GET", "/api/providers?keyword=Qwen&page=1&size=10", token, null);
        Map<String, Object> page = data(list);
        assertThat(page.get("total")).isEqualTo(1);
        assertThat((List<?>) page.get("items")).hasSize(1);

        Map<String, Object> badType = providerBody("Bad Type", "http://127.0.0.1:11434/v1", "x");
        badType.put("providerType", "ANTHROPIC");
        HttpResponse<String> badTypeResponse = send("POST", "/api/providers", token, badType);
        assertThat(badTypeResponse.statusCode()).isEqualTo(400);
        assertThat(json(badTypeResponse).get("code")).isEqualTo(40000);

        Map<String, Object> badUrl = providerBody("Bad Url", "ftp://127.0.0.1/v1", "x");
        HttpResponse<String> badUrlResponse = send("POST", "/api/providers", token, badUrl);
        assertThat(badUrlResponse.statusCode()).isEqualTo(400);
        assertThat(json(badUrlResponse).get("code")).isEqualTo(40000);

        HttpResponse<String> deleted = send("DELETE", "/api/providers/" + providerId, token, null);
        assertThat(deleted.statusCode()).isEqualTo(200);
        HttpResponse<String> missing = send("GET", "/api/providers/" + providerId, token, null);
        assertThat(missing.statusCode()).isEqualTo(404);
        assertThat(json(missing).get("code")).isEqualTo(40400);
    }

    @Test
    void providerTestCallsUpstreamAndWritesSuccessLog() throws Exception {
        AtomicReference<String> authorization = new AtomicReference<>();
        AtomicReference<String> requestBody = new AtomicReference<>();
        HttpServer stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/v1/chat/completions", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = "{\"id\":\"chatcmpl-1\",\"model\":\"mock-model\",\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":\"连接成功\"},\"finish_reason\":\"stop\"}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        stub.start();
        try {
            int stubPort = stub.getAddress().getPort();
            String token = login();
            String apiKey = "sk-live-test-key-7788";
            HttpResponse<String> created = send("POST", "/api/providers", token,
                    providerBody("Mock Model", "http://127.0.0.1:" + stubPort + "/v1", apiKey));
            String providerId = (String) data(created).get("providerId");

            HttpResponse<String> tested = send("POST", "/api/providers/" + providerId + "/test", token, null);
            assertThat(tested.statusCode()).isEqualTo(200);
            assertThat(tested.body()).doesNotContain(apiKey);
            Map<String, Object> result = data(tested);
            assertThat(result.get("success")).isEqualTo(true);
            assertThat(result.get("httpStatus")).isEqualTo(200);
            assertThat(result.get("reply")).isEqualTo("连接成功");
            assertThat(result.get("error")).isNull();
            assertThat(result.get("logId").toString()).hasSize(32);
            assertThat(((Number) result.get("latencyMs")).longValue()).isGreaterThanOrEqualTo(0);

            assertThat(authorization.get()).isEqualTo("Bearer " + apiKey);
            Map<String, Object> sentBody = parse(requestBody.get());
            assertThat(sentBody.get("model")).isEqualTo("mock-model");
            assertThat(sentBody.get("stream")).isEqualTo(false);
            assertThat(sentBody.get("messages").toString()).contains("请只回复：连接成功");

            HttpResponse<String> logs = send("GET", "/api/call-logs?page=1&size=10", token, null);
            Map<String, Object> logPage = data(logs);
            assertThat(logPage.get("total")).isEqualTo(1);
            Map<String, Object> log = firstItem(logPage);
            assertThat(log.get("success")).isEqualTo(true);
            assertThat(log.get("scene")).isEqualTo("CONNECTIVITY_TEST");
            assertThat(log.get("providerName")).isEqualTo("Mock Model");
            assertThat(log.get("replyPreview")).isEqualTo("连接成功");
            assertThat(log.get("httpStatus")).isEqualTo(200);
            assertThat(logs.body()).doesNotContain(apiKey);

            HttpResponse<String> failedOnly = send("GET", "/api/call-logs?success=false", token, null);
            assertThat(data(failedOnly).get("total")).isEqualTo(0);

            Map<String, Object> overview = data(send("GET", "/api/dashboard/overview", token, null));
            assertThat(overview.get("providerTotal")).isEqualTo(1);
            assertThat(overview.get("providerEnabled")).isEqualTo(1);
            assertThat(overview.get("callTotal")).isEqualTo(1);
            assertThat(overview.get("callSuccess")).isEqualTo(1);
            assertThat(overview.get("callFailure")).isEqualTo(0);
            assertThat(overview.get("todayCalls")).isEqualTo(1);
            assertThat((List<?>) overview.get("recentLogs")).hasSize(1);
            assertThat(((Map<?, ?>) overview.get("system")).get("dbProduct").toString()).contains("H2");
        } finally {
            stub.stop(0);
        }
    }

    @Test
    void providerTestLogsUpstreamFailureWithoutThrowing() throws Exception {
        HttpServer stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/fail/v1/chat/completions", exchange -> {
            byte[] response = "{\"error\":\"invalid api key\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(401, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        stub.start();
        try {
            int stubPort = stub.getAddress().getPort();
            String token = login();
            String apiKey = "sk-bad-key-00001111";
            HttpResponse<String> created = send("POST", "/api/providers", token,
                    providerBody("Rejecting Model", "http://127.0.0.1:" + stubPort + "/fail/v1", apiKey));
            String providerId = (String) data(created).get("providerId");

            HttpResponse<String> tested = send("POST", "/api/providers/" + providerId + "/test", token, null);
            assertThat(tested.statusCode()).isEqualTo(200);
            Map<String, Object> result = data(tested);
            assertThat(result.get("success")).isEqualTo(false);
            assertThat(result.get("httpStatus")).isEqualTo(401);
            assertThat(result.get("reply")).isNull();
            assertThat(result.get("error").toString()).contains("HTTP 401");
            assertThat(tested.body()).doesNotContain(apiKey);

            HttpResponse<String> logs = send("GET", "/api/call-logs?success=false", token, null);
            Map<String, Object> logPage = data(logs);
            assertThat(logPage.get("total")).isEqualTo(1);
            Map<String, Object> log = firstItem(logPage);
            assertThat(log.get("success")).isEqualTo(false);
            assertThat(log.get("errorMessage").toString()).contains("HTTP 401");
            assertThat(logs.body()).doesNotContain(apiKey);
        } finally {
            stub.stop(0);
        }
    }

    // ============================================================ 人格库

    @Test
    void personaCrudNormalizesTagsAndSearches() throws Exception {
        String token = login();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", "守门人");
        body.put("title", "城门守卫");
        body.put("description", "谨慎、守规矩");
        body.put("systemPrompt", "你是城门守卫。先喝止陌生人。");
        body.put("tags", "守卫, 城门，守卫");
        body.put("enabled", true);
        HttpResponse<String> created = send("POST", "/api/personas", token, body);
        assertThat(created.statusCode()).isEqualTo(200);
        Map<String, Object> view = data(created);
        String personaId = (String) view.get("personaId");
        assertThat(personaId).hasSize(32);
        assertThat(view.get("tags")).isEqualTo("守卫,城门");
        assertThat(view.get("systemPrompt")).isEqualTo("你是城门守卫。先喝止陌生人。");

        HttpResponse<String> duplicate = send("POST", "/api/personas", token, body);
        assertThat(duplicate.statusCode()).isEqualTo(409);
        assertThat(json(duplicate).get("code")).isEqualTo(40900);

        body.put("systemPrompt", "更新后的提示词。");
        body.put("enabled", false);
        HttpResponse<String> updated = send("PUT", "/api/personas/" + personaId, token, body);
        assertThat(updated.statusCode()).isEqualTo(200);
        assertThat(data(updated).get("systemPrompt")).isEqualTo("更新后的提示词。");
        assertThat(data(updated).get("enabled")).isEqualTo(false);

        Map<String, Object> page = data(send("GET", "/api/personas?keyword=城门", token, null));
        assertThat(page.get("total")).isEqualTo(1);

        Map<String, Object> invalid = new LinkedHashMap<>(body);
        invalid.put("name", "   ");
        HttpResponse<String> invalidResponse = send("POST", "/api/personas", token, invalid);
        assertThat(invalidResponse.statusCode()).isEqualTo(400);
        assertThat(json(invalidResponse).get("code")).isEqualTo(40000);

        assertThat(send("DELETE", "/api/personas/" + personaId, token, null).statusCode()).isEqualTo(200);
        HttpResponse<String> missing = send("GET", "/api/personas/" + personaId, token, null);
        assertThat(missing.statusCode()).isEqualTo(404);
        assertThat(json(missing).get("code")).isEqualTo(40400);
    }

    // ============================================================ 工具

    private String login() throws Exception {
        HttpResponse<String> response = send("POST", "/api/auth/login", null,
                Map.of("username", "admin", "password", "admin123"));
        assertThat(response.statusCode()).isEqualTo(200);
        return (String) data(response).get("token");
    }

    private Map<String, Object> providerBody(String name, String baseUrl, String apiKey) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("providerType", "OPENAI_COMPATIBLE");
        body.put("baseUrl", baseUrl);
        body.put("apiKey", apiKey);
        body.put("modelName", "mock-model");
        body.put("timeoutMs", 5000);
        body.put("enabled", true);
        body.put("remark", "集成测试");
        return body;
    }

    private HttpResponse<String> send(String method, String path, String token, Object body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "application/json")
                .timeout(java.time.Duration.ofSeconds(15));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (body == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.method(method, HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body),
                    StandardCharsets.UTF_8));
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> json(HttpResponse<String> response) {
        return (Map<String, Object>) objectMapper.readValue(response.body(), Object.class);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> data(HttpResponse<String> response) {
        return (Map<String, Object>) json(response).get("data");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parse(String text) {
        return (Map<String, Object>) objectMapper.readValue(text, Object.class);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> firstItem(Map<String, Object> page) {
        return ((List<Map<String, Object>>) page.get("items")).get(0);
    }
}
