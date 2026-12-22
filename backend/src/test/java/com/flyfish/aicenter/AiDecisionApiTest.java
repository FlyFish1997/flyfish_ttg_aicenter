package com.flyfish.aicenter;

import com.flyfish.aicenter.decision.DecisionDtos;
import com.flyfish.aicenter.persona.PersonaEntity;
import com.flyfish.aicenter.persona.PersonaRepository;
import com.flyfish.aicenter.worldview.WorldviewEntity;
import com.flyfish.aicenter.worldview.WorldviewRepository;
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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * /v2/decisions 的真实 HTTP 集成测试：随机端口、真实安全链、内存 H2、本机 JDK HttpServer 作模型上游桩。
 * 不访问外网；决策超时在测试里设为 500ms，以便真实验证 50400。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:aicenter-decision-test;DB_CLOSE_DELAY=-1",
        "app.admin.username=admin",
        "app.admin.password=admin123",
        "app.security.field-key=test-field-key-for-aicenter-0123456789abcdef",
        "app.decision.timeout-ms=500"
})
class AiDecisionApiTest {

    private static final String WORLDVIEW_ID = "11111111111111111111111111111111";
    private static final String PERSONA_ID = "22222222222222222222222222222222";
    private static final String CAMPAIGN_ID = "c1a2b3c4d5e6f708192a3b4c5d6e7f80";
    private static final String SECRET_PERSONA_TEXT = "雾中密语-只在提示词里";
    private static final String SECRET_DIALOGUE_TEXT = "暗号只在提示词里";

    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    WorldviewRepository worldviewRepository;

    @Autowired
    PersonaRepository personaRepository;

    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void cleanBusinessTables() {
        jdbc.update("delete from t_api_token");
        jdbc.update("delete from t_admin_token");
        jdbc.update("delete from t_ai_call_log");
        jdbc.update("delete from t_model_provider");
        jdbc.update("delete from t_persona");
        jdbc.update("delete from t_worldview");
        jdbc.update("delete from t_admin_user where role = 'USER'");
    }

    // ============================================================ 决策默认模型

    @Test
    void decisionDefaultModelIsUniqueOnlyEnabledAndClearedWhenDisabled() throws Exception {
        String token = login();
        HttpResponse<String> first = send("POST", "/api/providers", token,
                providerBody("Provider A", "http://127.0.0.1:1/v1", true, true));
        assertThat(first.statusCode()).isEqualTo(200);
        Map<String, Object> a = data(first);
        String aId = (String) a.get("providerId");
        assertThat(a.get("decisionDefault")).isEqualTo(true);

        HttpResponse<String> second = send("POST", "/api/providers", token,
                providerBody("Provider B", "http://127.0.0.1:1/v1", true, true));
        assertThat(second.statusCode()).isEqualTo(200);
        Map<String, Object> b = data(second);
        String bId = (String) b.get("providerId");
        assertThat(b.get("decisionDefault")).isEqualTo(true);
        assertThat(data(send("GET", "/api/providers/" + aId, token, null)).get("decisionDefault")).isEqualTo(false);
        assertThat(jdbc.queryForObject("select count(*) from t_model_provider where decision_default = 1", Integer.class))
                .isEqualTo(1);

        HttpResponse<String> disabledDefault = send("POST", "/api/providers", token,
                providerBody("Provider C", "http://127.0.0.1:1/v1", false, true));
        assertThat(disabledDefault.statusCode()).isEqualTo(400);
        assertThat(json(disabledDefault).get("code")).isEqualTo(40000);

        // 停用默认模型：未显式传 decisionDefault 时自动清除标记；显式 true 与停用冲突则拒绝。
        Map<String, Object> disableB = providerBody("Provider B", "http://127.0.0.1:1/v1", false, null);
        disableB.remove("decisionDefault");
        HttpResponse<String> disabled = send("PUT", "/api/providers/" + bId, token, disableB);
        assertThat(disabled.statusCode()).isEqualTo(200);
        assertThat(data(disabled).get("decisionDefault")).isEqualTo(false);
        assertThat(jdbc.queryForObject("select count(*) from t_model_provider where decision_default = 1", Integer.class))
                .isZero();
        Map<String, Object> conflict = providerBody("Provider B", "http://127.0.0.1:1/v1", false, true);
        HttpResponse<String> conflictResponse = send("PUT", "/api/providers/" + bId, token, conflict);
        assertThat(conflictResponse.statusCode()).isEqualTo(400);
        assertThat(json(conflictResponse).get("code")).isEqualTo(40000);

        // 重新启用并标记为默认；再标记 A 时 B 的标记被清除。
        HttpResponse<String> reEnabled = send("PUT", "/api/providers/" + bId, token,
                providerBody("Provider B", "http://127.0.0.1:1/v1", true, true));
        assertThat(data(reEnabled).get("decisionDefault")).isEqualTo(true);
        HttpResponse<String> markA = send("PUT", "/api/providers/" + aId, token,
                providerBody("Provider A", "http://127.0.0.1:1/v1", true, true));
        assertThat(data(markA).get("decisionDefault")).isEqualTo(true);
        assertThat(data(send("GET", "/api/providers/" + bId, token, null)).get("decisionDefault")).isEqualTo(false);
        assertThat(jdbc.queryForObject("select count(*) from t_model_provider where decision_default = 1", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void missingDefaultModelReturns50200AndLogsFailure() throws Exception {
        String token = login();
        saveWorldviewAndPersona(true);
        HttpResponse<String> response = send("POST", "/v2/decisions", token, sampleRequest("req-no-default", List.of("end_turn"), null));
        assertThat(response.statusCode()).isEqualTo(502);
        assertThat(json(response).get("code")).isEqualTo(50200);
        assertThat(json(response).get("message").toString()).contains("未配置可用的决策默认模型");
        Map<String, Object> log = firstItem(data(send("GET", "/api/call-logs?scene=DECISION", token, null)));
        assertThat(log.get("success")).isEqualTo(false);
        assertThat(log.get("scene")).isEqualTo("DECISION");
        assertThat(log.get("providerName")).isNull();
        assertThat(log.get("errorMessage").toString()).contains("未配置可用的决策默认模型");
    }

    // ============================================================ 成功路径与日志

    @Test
    void successToolCallWorksWithApiTokenSendsPromptAndToolsAndLogsMetadataOnly() throws Exception {
        AtomicReference<String> upstreamAuth = new AtomicReference<>();
        AtomicReference<String> upstreamBody = new AtomicReference<>();
        HttpServer stub = startStub(toolCallResponse("move", "{\"toRowNo\":5,\"toColNo\":7}"), 200, 0, upstreamAuth, upstreamBody, new AtomicInteger());
        try {
            String adminToken = login();
            saveWorldviewAndPersona(true);
            String apiKey = "sk-decision-success-key-8899";
            HttpResponse<String> created = send("POST", "/api/providers", adminToken,
                    providerBody("Decision Model", "http://127.0.0.1:" + stub.getAddress().getPort() + "/v1", true, true, apiKey));
            assertThat(created.statusCode()).isEqualTo(200);

            // 协议约定复用平台 API 鉴权令牌（aic_ 前缀），这里用真实的 API 令牌而不是登录会话。
            HttpResponse<String> tokenCreated = send("POST", "/api/auth/tokens", adminToken, Map.of("name", "PRD 决策调用"));
            assertThat(tokenCreated.statusCode()).isEqualTo(200);
            String apiToken = (String) data(tokenCreated).get("token");
            assertThat(apiToken).startsWith("aic_");

            List<Map<String, Object>> tools = toolDefs("move", "end_turn");
            DecisionDtos.DecisionRequest request = sampleRequest("req-success-000000000000000001", "move", "end_turn");
            HttpResponse<String> response = send("POST", "/v2/decisions", apiToken, request);

            assertThat(response.statusCode()).isEqualTo(200);
            Map<String, Object> body = json(response);
            assertThat(body.get("code")).isEqualTo(0);
            Map<String, Object> data = data(response);
            assertThat(data.get("protocolVersion")).isEqualTo("2.0");
            assertThat(data.get("requestId")).isEqualTo("req-success-000000000000000001");
            assertThat(data.get("toolName")).isEqualTo("move");
            assertThat(((Map<?, ?>) data.get("arguments")).get("toRowNo")).isEqualTo(5);
            assertThat(((Map<?, ?>) data.get("arguments")).get("toColNo")).isEqualTo(7);
            assertThat(response.body()).doesNotContain(apiKey).doesNotContain(SECRET_PERSONA_TEXT)
                    .doesNotContain(SECRET_DIALOGUE_TEXT).doesNotContain("你能够做的操作有");

            assertThat(upstreamAuth.get()).isEqualTo("Bearer " + apiKey);
            Map<String, Object> sent = parse(upstreamBody.get());
            assertThat(sent.get("model")).isEqualTo("mock-model");
            assertThat(sent.get("stream")).isEqualTo(false);
            List<?> messages = (List<?>) sent.get("messages");
            assertThat(messages).hasSize(1);
            Map<?, ?> message = (Map<?, ?>) messages.get(0);
            assertThat(message.get("role")).isEqualTo("user");
            String prompt = (String) message.get("content");
            assertThat(prompt).startsWith("你的名字是守门人，所处的世界是：灰港\n灰港是一座雾中的港口，你是这样一个人：" + SECRET_PERSONA_TEXT + "。");
            assertThat(prompt).contains("你和这些人发生过对话：第12回合，守门人对旅人说“" + SECRET_DIALOGUE_TEXT + "”");
            assertThat(prompt).contains("你拥有这些物品：治疗药水×2：恢复少量生命值。");
            assertThat(prompt).contains("你能够做的操作有：移动、结束回合。如你没有想做的事情，应选择结束回合。");
            assertThat(prompt).doesNotContain("你刚才选择的操作");
            assertThat(sent.get("tools")).isEqualTo(tools);
            // 模型上游只收到提示词与工具定义，不收到鉴权令牌。
            assertThat(upstreamBody.get()).doesNotContain(apiToken).doesNotContain("sk-decision-success-key-8899");

            // 日志只保留元数据与结果：能按场景与结果筛选，不含提示词、原文、参数、密钥。
            HttpResponse<String> logsResponse = send("GET", "/api/call-logs?scene=DECISION&success=true&page=1&size=10", adminToken, null);
            assertThat(logsResponse.statusCode()).isEqualTo(200);
            Map<String, Object> logs = data(logsResponse);
            assertThat(logs.get("total")).isEqualTo(1);
            Map<String, Object> log = firstItem(logs);
            assertThat(log.get("scene")).isEqualTo("DECISION");
            assertThat(log.get("providerName")).isEqualTo("Decision Model");
            assertThat(log.get("modelName")).isEqualTo("mock-model");
            assertThat(log.get("requestId")).isEqualTo("req-success-000000000000000001");
            assertThat(log.get("campaignId")).isEqualTo(CAMPAIGN_ID);
            assertThat(log.get("personaId")).isEqualTo(PERSONA_ID);
            assertThat(log.get("toolName")).isEqualTo("move");
            assertThat(log.get("success")).isEqualTo(true);
            assertThat(log.get("replyPreview")).isNull();
            assertThat(log.get("errorMessage")).isNull();
            assertThat(log.get("httpStatus")).isEqualTo(200);
            assertThat(((Number) log.get("latencyMs")).longValue()).isGreaterThanOrEqualTo(0);
            String logsBody = logsResponse.body();
            assertThat(logsBody).doesNotContain(apiKey).doesNotContain(apiToken)
                    .doesNotContain(SECRET_PERSONA_TEXT).doesNotContain(SECRET_DIALOGUE_TEXT)
                    .doesNotContain("你能够做的操作有").doesNotContain("toRowNo").doesNotContain("恢复少量生命值");
            assertThat(data(send("GET", "/api/call-logs?scene=CONNECTIVITY_TEST", adminToken, null)).get("total")).isEqualTo(0);
            assertThat(data(send("GET", "/api/call-logs?scene=DECISION&success=false", adminToken, null)).get("total")).isEqualTo(0);
            assertThat(data(send("GET", "/api/call-logs?success=true", adminToken, null)).get("total")).isEqualTo(1);
        } finally {
            stub.stop(0);
        }
    }

    @Test
    void unknownToolNameIsPassedThroughForPrdToJudge() throws Exception {
        HttpServer stub = startStub(toolCallResponse("teleport", "{\"x\":1}"), 200, 0, new AtomicReference<>(), new AtomicReference<>(), new AtomicInteger());
        try {
            String token = login();
            saveWorldviewAndPersona(true);
            createDefaultProvider(token, stub, "sk-unknown-tool-key");
            HttpResponse<String> response = send("POST", "/v2/decisions", token,
                    sampleRequest("req-unknown-tool-0000000001", List.of("move", "end_turn"), null));
            assertThat(response.statusCode()).isEqualTo(200);
            Map<String, Object> data = data(response);
            assertThat(data.get("toolName")).isEqualTo("teleport");
            assertThat(((Map<?, ?>) data.get("arguments")).get("x")).isEqualTo(1);
            Map<String, Object> log = firstItem(data(send("GET", "/api/call-logs?scene=DECISION", token, null)));
            assertThat(log.get("success")).isEqualTo(true);
            assertThat(log.get("toolName")).isEqualTo("teleport");
        } finally {
            stub.stop(0);
        }
    }

    // ============================================================ 模型失败与超时

    @Test
    void plainTextReplyWithoutToolCallReturns50200AndLogsFailure() throws Exception {
        String plain = "{\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":\"我只想聊天\"}}]}";
        HttpServer stub = startStub(plain, 200, 0, new AtomicReference<>(), new AtomicReference<>(), new AtomicInteger());
        try {
            String token = login();
            saveWorldviewAndPersona(true);
            createDefaultProvider(token, stub, "sk-fail-text-key");
            HttpResponse<String> response = send("POST", "/v2/decisions", token,
                    sampleRequest("req-plain-text-000000000001", List.of("end_turn"), null));
            assertThat(response.statusCode()).isEqualTo(502);
            assertThat(json(response).get("code")).isEqualTo(50200);
            assertThat(json(response).get("message").toString()).contains("没有返回可解析的工具调用");
            assertThat(response.body()).doesNotContain("sk-fail-text-key");
            Map<String, Object> log = firstItem(data(send("GET", "/api/call-logs?scene=DECISION", token, null)));
            assertThat(log.get("success")).isEqualTo(false);
            assertThat(log.get("toolName")).isNull();
            assertThat(log.get("errorMessage").toString()).contains("没有返回可解析的工具调用");
            assertThat(log.get("requestId")).isEqualTo("req-plain-text-000000000001");
        } finally {
            stub.stop(0);
        }
    }

    @Test
    void invalidUpstreamJsonAndInvalidToolArgumentsReturn50200() throws Exception {
        HttpServer invalidJson = startStub("这不是 JSON", 200, 0, new AtomicReference<>(), new AtomicReference<>(), new AtomicInteger());
        try {
            String token = login();
            saveWorldviewAndPersona(true);
            createDefaultProvider(token, invalidJson, "sk-invalid-json-key");
            HttpResponse<String> response = send("POST", "/v2/decisions", token,
                    sampleRequest("req-invalid-json-000000001", List.of("end_turn"), null));
            assertThat(response.statusCode()).isEqualTo(502);
            assertThat(json(response).get("code")).isEqualTo(50200);
            assertThat(json(response).get("message").toString()).contains("不是合法 JSON");
        } finally {
            invalidJson.stop(0);
        }

        cleanBusinessTables();
        HttpServer badArgs = startStub(toolCallResponse("move", "{not-json"), 200, 0, new AtomicReference<>(), new AtomicReference<>(), new AtomicInteger());
        try {
            String token = login();
            saveWorldviewAndPersona(true);
            createDefaultProvider(token, badArgs, "sk-bad-args-key");
            HttpResponse<String> response = send("POST", "/v2/decisions", token,
                    sampleRequest("req-bad-arguments-000000001", List.of("move", "end_turn"), null));
            assertThat(response.statusCode()).isEqualTo(502);
            assertThat(json(response).get("code")).isEqualTo(50200);
            assertThat(json(response).get("message").toString()).contains("工具调用参数不是合法 JSON");
            Map<String, Object> log = firstItem(data(send("GET", "/api/call-logs?scene=DECISION", token, null)));
            assertThat(log.get("success")).isEqualTo(false);
            assertThat(log.get("errorMessage").toString()).contains("工具调用参数不是合法 JSON");
        } finally {
            badArgs.stop(0);
        }
    }

    @Test
    void upstreamNon2xxReturns50200WithUpstreamStatus() throws Exception {
        HttpServer stub = startStub("{\"error\":\"boom\"}", 500, 0, new AtomicReference<>(), new AtomicReference<>(), new AtomicInteger());
        try {
            String token = login();
            saveWorldviewAndPersona(true);
            createDefaultProvider(token, stub, "sk-upstream-500-key");
            HttpResponse<String> response = send("POST", "/v2/decisions", token,
                    sampleRequest("req-upstream-500-0000000001", List.of("end_turn"), null));
            assertThat(response.statusCode()).isEqualTo(502);
            assertThat(json(response).get("code")).isEqualTo(50200);
            assertThat(json(response).get("message").toString()).contains("HTTP 500");
            Map<String, Object> log = firstItem(data(send("GET", "/api/call-logs?scene=DECISION", token, null)));
            assertThat(log.get("success")).isEqualTo(false);
            assertThat(log.get("httpStatus")).isEqualTo(500);
            assertThat(log.get("errorMessage").toString()).contains("HTTP 500");
        } finally {
            stub.stop(0);
        }
    }

    @Test
    void modelTimeoutReturns50400AndLogsFailure() throws Exception {
        HttpServer stub = startStub(toolCallResponse("end_turn", "{}"), 200, 1600, new AtomicReference<>(), new AtomicReference<>(), new AtomicInteger());
        try {
            String token = login();
            saveWorldviewAndPersona(true);
            createDefaultProvider(token, stub, "sk-timeout-key");
            long started = System.nanoTime();
            HttpResponse<String> response = send("POST", "/v2/decisions", token,
                    sampleRequest("req-timeout-000000000000001", List.of("end_turn"), null));
            long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
            assertThat(response.statusCode()).isEqualTo(504);
            assertThat(json(response).get("code")).isEqualTo(50400);
            assertThat(json(response).get("message").toString()).contains("超时");
            assertThat(elapsedMs).isLessThan(1500L);
            Map<String, Object> log = firstItem(data(send("GET", "/api/call-logs?scene=DECISION", token, null)));
            assertThat(log.get("success")).isEqualTo(false);
            assertThat(log.get("httpStatus")).isNull();
            assertThat(log.get("errorMessage").toString()).contains("超时");
        } finally {
            stub.stop(0);
        }
    }

    // ============================================================ 人格、鉴权与请求校验

    @Test
    void missingOrDisabledPersonaReturns40400WithoutCallingUpstream() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        HttpServer stub = startStub(toolCallResponse("end_turn", "{}"), 200, 0, new AtomicReference<>(), new AtomicReference<>(), hits);
        try {
            String token = login();
            saveWorldviewAndPersona(false);
            createDefaultProvider(token, stub, "sk-persona-key");
            HttpResponse<String> disabled = send("POST", "/v2/decisions", token,
                    sampleRequest("req-disabled-persona-00000001", List.of("end_turn"), null));
            assertThat(disabled.statusCode()).isEqualTo(404);
            assertThat(json(disabled).get("code")).isEqualTo(40400);
            assertThat(hits.get()).isZero();

            DecisionDtos.DecisionRequest missingPersona = withPersona(sampleRequest("req-missing-persona-000000001", List.of("end_turn"), null),
                    "ffffffffffffffffffffffffffffffff");
            HttpResponse<String> missing = send("POST", "/v2/decisions", token, missingPersona);
            assertThat(missing.statusCode()).isEqualTo(404);
            assertThat(json(missing).get("code")).isEqualTo(40400);
            assertThat(hits.get()).isZero();
            assertThat(data(send("GET", "/api/call-logs", token, null)).get("total")).isEqualTo(0);
        } finally {
            stub.stop(0);
        }
    }

    @Test
    void invalidTokenVersionToolsAndShapeAreRejectedWithContractCodes() throws Exception {
        HttpServer stub = startStub(toolCallResponse("end_turn", "{}"), 200, 0, new AtomicReference<>(), new AtomicReference<>(), new AtomicInteger());
        try {
            String token = login();
            saveWorldviewAndPersona(true);
            createDefaultProvider(token, stub, "sk-validation-key");
            DecisionDtos.DecisionRequest valid = sampleRequest("req-validation-00000000001", List.of("end_turn"), null);

            HttpResponse<String> anonymous = send("POST", "/v2/decisions", null, valid);
            assertThat(anonymous.statusCode()).isEqualTo(401);
            assertThat(json(anonymous).get("code")).isEqualTo(40100);

            HttpResponse<String> badToken = send("POST", "/v2/decisions", "not-a-real-token", valid);
            assertThat(badToken.statusCode()).isEqualTo(401);
            assertThat(json(badToken).get("code")).isEqualTo(40100);

            HttpResponse<String> wrongVersion = send("POST", "/v2/decisions", token,
                    copyWithVersion(valid, "1.0"));
            assertThat(wrongVersion.statusCode()).isEqualTo(400);
            assertThat(json(wrongVersion).get("code")).isEqualTo(40000);
            assertThat(json(wrongVersion).get("message").toString()).contains("不支持的协议版本");

            HttpResponse<String> emptyTools = send("POST", "/v2/decisions", token,
                    sampleRequest("req-empty-tools-000000000001", List.of(), null));
            assertThat(emptyTools.statusCode()).isEqualTo(400);
            assertThat(json(emptyTools).get("code")).isEqualTo(40000);

            List<Map<String, Object>> badShape = new ArrayList<>();
            badShape.add(Map.of("type", "function", "function", Map.of("name", " ")));
            HttpResponse<String> invalidTool = send("POST", "/v2/decisions", token,
                    sampleRequestWithTools("req-invalid-tool-00000000001", badShape, null));
            assertThat(invalidTool.statusCode()).isEqualTo(400);
            assertThat(json(invalidTool).get("code")).isEqualTo(40000);
            assertThat(json(invalidTool).get("message").toString()).contains("function.name");

            HttpResponse<String> missingState = send("POST", "/v2/decisions", token, Map.of("protocolVersion", "2.0"));
            assertThat(missingState.statusCode()).isEqualTo(400);
            assertThat(json(missingState).get("code")).isEqualTo(40000);
        } finally {
            stub.stop(0);
        }
    }

    // ============================================================ 用户用量统计与额度

    @Test
    void decisionAndConnectivityCallsCaptureReportedUsageAndAttributeToCurrentUser() throws Exception {
        String adminToken = login();
        saveWorldviewAndPersona(true);
        Map<String, Object> usage150 = new LinkedHashMap<>();
        usage150.put("prompt_tokens", 120);
        usage150.put("completion_tokens", 30);
        usage150.put("total_tokens", 150);
        AtomicInteger decisionHits = new AtomicInteger();
        HttpServer decisionStub = startStub(toolCallResponseWithUsage("move", "{\"toRowNo\":2,\"toColNo\":3}", usage150),
                200, 0, new AtomicReference<>(), new AtomicReference<>(), decisionHits);
        // 连通性测试响应的 usage 故意不提供 total_tokens，验证由输入 + 输出推导。
        Map<String, Object> usage15 = new LinkedHashMap<>();
        usage15.put("prompt_tokens", 10);
        usage15.put("completion_tokens", 5);
        AtomicInteger connectivityHits = new AtomicInteger();
        HttpServer connectivityStub = startStub(plainResponseWithUsage("连接成功", usage15),
                200, 0, new AtomicReference<>(), new AtomicReference<>(), connectivityHits);
        try {
            createDefaultProvider(adminToken, decisionStub, "sk-usage-decision");
            HttpResponse<String> plainProvider = send("POST", "/api/providers", adminToken,
                    providerBody("Connectivity Usage Model", "http://127.0.0.1:" + connectivityStub.getAddress().getPort() + "/v1",
                            true, false, "sk-usage-connectivity"));
            assertThat(plainProvider.statusCode()).isEqualTo(200);
            String plainProviderId = (String) data(plainProvider).get("providerId");

            String apiToken = (String) data(send("POST", "/api/auth/tokens", adminToken, Map.of("name", "usage-decision"))).get("token");
            assertThat(send("POST", "/v2/decisions", apiToken,
                    sampleRequest("req-usage-000000000000000001", "move", "end_turn")).statusCode()).isEqualTo(200);
            assertThat(send("POST", "/api/providers/" + plainProviderId + "/test", adminToken, null).statusCode()).isEqualTo(200);
            assertThat(decisionHits.get()).isEqualTo(1);
            assertThat(connectivityHits.get()).isEqualTo(1);

            Map<String, Object> admin = findUser(adminToken, (String) data(send("GET", "/api/auth/me", adminToken, null)).get("userId"));
            assertThat(admin.get("callCount")).isEqualTo(2);
            assertThat(admin.get("promptTokens")).isEqualTo(130);
            assertThat(admin.get("completionTokens")).isEqualTo(35);
            assertThat(admin.get("totalTokens")).isEqualTo(165);
            assertThat(admin.get("callLimit")).isNull();
            assertThat(admin.get("tokenLimit")).isNull();

            Map<String, Object> decisionLog = firstItem(data(send("GET", "/api/call-logs?scene=DECISION", adminToken, null)));
            assertThat(decisionLog.get("userId")).isEqualTo(admin.get("userId"));
            assertThat(decisionLog.get("promptTokens")).isEqualTo(120);
            assertThat(decisionLog.get("completionTokens")).isEqualTo(30);
            assertThat(decisionLog.get("totalTokens")).isEqualTo(150);
            Map<String, Object> connectivityLog = firstItem(data(send("GET", "/api/call-logs?scene=CONNECTIVITY_TEST", adminToken, null)));
            assertThat(connectivityLog.get("userId")).isEqualTo(admin.get("userId"));
            assertThat(connectivityLog.get("totalTokens")).isEqualTo(15);
        } finally {
            decisionStub.stop(0);
            connectivityStub.stop(0);
        }
    }

    @Test
    void adminSetsPerUserQuotaAndExhaustedCallOrTokenQuotaRejectsBeforeUpstream() throws Exception {
        String adminToken = login();
        saveWorldviewAndPersona(true);
        String userId = "prd_quota_user";
        assertThat(send("POST", "/api/admin/users", adminToken, Map.of("userId", userId, "displayName", "额度测试用户")).statusCode()).isEqualTo(200);
        String userLogin = (String) data(send("POST", "/api/auth/login", null, Map.of("username", userId, "password", userId))).get("token");
        String userApiToken = (String) data(send("POST", "/api/auth/tokens", userLogin, Map.of("name", "quota-decision"))).get("token");
        Map<String, Object> usage150 = new LinkedHashMap<>();
        usage150.put("prompt_tokens", 100);
        usage150.put("completion_tokens", 50);
        usage150.put("total_tokens", 150);
        AtomicInteger hits = new AtomicInteger();
        HttpServer stub = startStub(toolCallResponseWithUsage("move", "{\"toRowNo\":2,\"toColNo\":3}", usage150),
                200, 0, new AtomicReference<>(), new AtomicReference<>(), hits);
        try {
            createDefaultProvider(adminToken, stub, "sk-quota-decision");

            // 管理员设置额度；普通用户不得修改额度。
            HttpResponse<String> quota = send("PUT", "/api/admin/users/" + userId + "/quota", adminToken, Map.of("callLimit", 1, "tokenLimit", 1000));
            assertThat(quota.statusCode()).isEqualTo(200);
            assertThat(data(quota).get("callLimit")).isEqualTo(1);
            assertThat(data(quota).get("tokenLimit")).isEqualTo(1000);
            assertThat(send("PUT", "/api/admin/users/" + userId + "/quota", userLogin, Map.of("callLimit", 9)).statusCode()).isEqualTo(403);
            assertThat(send("PUT", "/api/admin/users/" + userId + "/quota", adminToken, Map.of("callLimit", -1)).statusCode()).isEqualTo(400);

            // 第 1 次：额度内，真实调用上游并记录 usage + 归属用户。
            HttpResponse<String> first = send("POST", "/v2/decisions", userApiToken,
                    sampleRequest("req-quota-000000000000000001", "move", "end_turn"));
            assertThat(first.statusCode()).isEqualTo(200);
            assertThat(hits.get()).isEqualTo(1);
            Map<String, Object> userRow = findUser(adminToken, userId);
            assertThat(userRow.get("callCount")).isEqualTo(1);
            assertThat(userRow.get("totalTokens")).isEqualTo(150);

            // 第 2 次：调用次数上限 1 已满 → 429/42900，不访问上游、不新增日志、不占他人额度。
            HttpResponse<String> callLimited = send("POST", "/v2/decisions", userApiToken,
                    sampleRequest("req-quota-000000000000000002", "move", "end_turn"));
            assertThat(callLimited.statusCode()).isEqualTo(429);
            assertThat(json(callLimited).get("code")).isEqualTo(42900);
            assertThat(json(callLimited).get("message").toString()).contains("调用次数额度已用尽");
            assertThat(hits.get()).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from t_ai_call_log where user_id = ?", Integer.class, userId)).isEqualTo(1);

            // 放开次数、把 Token 上限降到已用量以下 → Token 额度拒绝；仍不访问上游。
            assertThat(send("PUT", "/api/admin/users/" + userId + "/quota", adminToken, Map.of("tokenLimit", 100)).statusCode()).isEqualTo(200);
            Map<String, Object> noCallLimit = new LinkedHashMap<>();
            noCallLimit.put("callLimit", (Object) null);
            noCallLimit.put("tokenLimit", 100);
            assertThat(send("PUT", "/api/admin/users/" + userId + "/quota", adminToken, noCallLimit).statusCode()).isEqualTo(200);
            HttpResponse<String> tokenLimited = send("POST", "/v2/decisions", userApiToken,
                    sampleRequest("req-quota-000000000000000003", "move", "end_turn"));
            assertThat(tokenLimited.statusCode()).isEqualTo(429);
            assertThat(json(tokenLimited).get("code")).isEqualTo(42900);
            assertThat(json(tokenLimited).get("message").toString()).contains("Token 用量额度已用尽");
            assertThat(hits.get()).isEqualTo(1);

            // 调高 Token 上限 → 第 2 次真实调用成功，累计 300 Token。
            Map<String, Object> raised = new LinkedHashMap<>();
            raised.put("callLimit", (Object) null);
            raised.put("tokenLimit", 1000);
            assertThat(send("PUT", "/api/admin/users/" + userId + "/quota", adminToken, raised).statusCode()).isEqualTo(200);
            assertThat(send("POST", "/v2/decisions", userApiToken,
                    sampleRequest("req-quota-000000000000000004", "move", "end_turn")).statusCode()).isEqualTo(200);
            assertThat(hits.get()).isEqualTo(2);
            userRow = findUser(adminToken, userId);
            assertThat(userRow.get("callCount")).isEqualTo(2);
            assertThat(userRow.get("totalTokens")).isEqualTo(300);
            // 被额度拒绝的请求没有写日志：调用日志仍只有 2 条用户归属记录。
            assertThat(jdbc.queryForObject("select count(*) from t_ai_call_log where user_id = ?", Integer.class, userId)).isEqualTo(2);
            // 管理员自己的统计不受普通用户调用影响。
            String adminId = (String) data(send("GET", "/api/auth/me", adminToken, null)).get("userId");
            assertThat(findUser(adminToken, adminId).get("callCount")).isEqualTo(0);
            // 管理员按用户维度查询调用日志：只返回该用户的记录，并继续支持场景 / 结果组合筛选。
            Map<String, Object> userLogs = data(send("GET", "/api/call-logs?userId=" + userId, adminToken, null));
            assertThat(userLogs.get("total")).isEqualTo(2);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> userItems = (List<Map<String, Object>>) userLogs.get("items");
            assertThat(userItems).allMatch(item -> userId.equals(item.get("userId")));
            assertThat(data(send("GET", "/api/call-logs?userId=" + adminId, adminToken, null)).get("total")).isEqualTo(0);
            assertThat(data(send("GET", "/api/call-logs?userId=" + userId + "&scene=DECISION&success=true", adminToken, null)).get("total")).isEqualTo(2);
            assertThat(data(send("GET", "/api/call-logs?userId=" + userId + "&success=false", adminToken, null)).get("total")).isEqualTo(0);
        } finally {
            stub.stop(0);
        }
    }

    // ============================================================ 测试夹具

    @SuppressWarnings("unchecked")
    private Map<String, Object> findUser(String adminToken, String userId) throws Exception {
        HttpResponse<String> response = send("GET", "/api/admin/users", adminToken, null);
        assertThat(response.statusCode()).isEqualTo(200);
        List<Map<String, Object>> users = (List<Map<String, Object>>) json(response).get("data");
        return users.stream().filter(u -> userId.equals(u.get("userId"))).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private String toolCallResponseWithUsage(String toolName, String argumentsJson, Map<String, Object> usage) throws Exception {
        Map<String, Object> response = (Map<String, Object>) objectMapper.readValue(toolCallResponse(toolName, argumentsJson), Object.class);
        response.put("usage", usage);
        return objectMapper.writeValueAsString(response);
    }

    private String plainResponseWithUsage(String content, Map<String, Object> usage) throws Exception {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("role", "assistant");
        message.put("content", content);
        Map<String, Object> choice = new LinkedHashMap<>();
        choice.put("index", 0);
        choice.put("message", message);
        choice.put("finish_reason", "stop");
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("id", "chatcmpl-usage-connectivity");
        response.put("model", "mock-model");
        response.put("choices", List.of(choice));
        response.put("usage", usage);
        return objectMapper.writeValueAsString(response);
    }

    private void saveWorldviewAndPersona(boolean enabled) {
        LocalDateTime now = LocalDateTime.now();
        WorldviewEntity worldview = new WorldviewEntity();
        worldview.setWorldviewId(WORLDVIEW_ID);
        worldview.setName("灰港");
        worldview.setContent("灰港是一座雾中的港口");
        worldview.setOwnerUserId("admin");
        worldview.setDimension("admin/shop");
        worldview.setExternalId("ext-world-1");
        worldview.setCreatedAt(now);
        worldview.setUpdatedAt(now);
        worldviewRepository.save(worldview);

        PersonaEntity persona = new PersonaEntity();
        persona.setPersonaId(PERSONA_ID);
        persona.setWorldviewId(WORLDVIEW_ID);
        persona.setExternalId("ext-persona-1");
        persona.setName("守门人");
        persona.setTitle("城门守卫");
        persona.setDescription(SECRET_PERSONA_TEXT);
        persona.setTags("守卫");
        persona.setEnabled(enabled);
        persona.setCreatedAt(now);
        persona.setUpdatedAt(now);
        personaRepository.save(persona);
    }

    private void createDefaultProvider(String token, HttpServer stub, String apiKey) throws Exception {
        HttpResponse<String> created = send("POST", "/api/providers", token,
                providerBody("Decision Model", "http://127.0.0.1:" + stub.getAddress().getPort() + "/v1", true, true, apiKey));
        assertThat(created.statusCode()).isEqualTo(200);
        assertThat(data(created).get("decisionDefault")).isEqualTo(true);
    }

    private Map<String, Object> providerBody(String name, String baseUrl, boolean enabled, Boolean decisionDefault) {
        return providerBody(name, baseUrl, enabled, decisionDefault, "sk-test-key");
    }

    private Map<String, Object> providerBody(String name, String baseUrl, boolean enabled, Boolean decisionDefault, String apiKey) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("providerType", "OPENAI_COMPATIBLE");
        body.put("baseUrl", baseUrl);
        body.put("apiKey", apiKey);
        body.put("modelName", "mock-model");
        body.put("timeoutMs", 5000);
        body.put("enabled", enabled);
        if (decisionDefault != null) {
            body.put("decisionDefault", decisionDefault);
        }
        body.put("remark", "决策集成测试");
        return body;
    }

    private DecisionDtos.DecisionRequest sampleRequest(String requestId, List<String> toolNames, DecisionDtos.Feedback feedback) {
        return sampleRequestWithTools(requestId, toolDefs(toolNames.toArray(String[]::new)), feedback);
    }

    private DecisionDtos.DecisionRequest sampleRequest(String requestId, String toolName, String secondToolName) {
        return sampleRequest(requestId, List.of(toolName, secondToolName), null);
    }

    private DecisionDtos.DecisionRequest sampleRequestWithTools(String requestId, List<Map<String, Object>> tools, DecisionDtos.Feedback feedback) {
        DecisionDtos.State state = new DecisionDtos.State(
                "守门人", 5, "战士", 2, 12, 12, 5, 5, 8, 3, 4,
                new DecisionDtos.Attributes(8, 7, 4, 6, 5), false, true, false,
                List.of(), List.of(new DecisionDtos.Item("ci-potion-01", "治疗药水", 2, "恢复少量生命值。")),
                List.of(), List.of(), List.of(),
                List.of(new DecisionDtos.VisionCell(4, 7, "FLOOR", true)),
                List.of(new DecisionDtos.VisibleCharacter("cc02", "旅人", "PLAYER", 5, 8)));
        DecisionDtos.History history = new DecisionDtos.History(
                List.of(new DecisionDtos.HistoryEntry(12, "第12回合，守门人对旅人说话")),
                List.of(new DecisionDtos.HistoryEntry(12, "第12回合，守门人对旅人说“" + SECRET_DIALOGUE_TEXT + "”")));
        return new DecisionDtos.DecisionRequest("2.0", requestId, CAMPAIGN_ID, 12, 2,
                new DecisionDtos.Npc("cc01", "char01", "守门人", PERSONA_ID), state, history, tools, feedback);
    }

    private DecisionDtos.DecisionRequest withPersona(DecisionDtos.DecisionRequest r, String personaId) {
        DecisionDtos.Npc npc = new DecisionDtos.Npc(r.npc().campaignCharacterId(), r.npc().characterId(), r.npc().characterName(), personaId);
        return new DecisionDtos.DecisionRequest(r.protocolVersion(), r.requestId(), r.campaignId(), r.roundNo(), r.stepNo(),
                npc, r.state(), r.history(), r.tools(), r.feedback());
    }

    private DecisionDtos.DecisionRequest copyWithVersion(DecisionDtos.DecisionRequest r, String version) {
        return new DecisionDtos.DecisionRequest(version, r.requestId(), r.campaignId(), r.roundNo(), r.stepNo(),
                r.npc(), r.state(), r.history(), r.tools(), r.feedback());
    }

    private List<Map<String, Object>> toolDefs(String... names) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (String name : names) {
            Map<String, Object> function = new LinkedHashMap<>();
            function.put("name", name);
            function.put("description", "测试工具 " + name);
            Map<String, Object> properties = new LinkedHashMap<>();
            if ("move".equals(name)) {
                properties.put("toRowNo", Map.of("type", "integer"));
                properties.put("toColNo", Map.of("type", "integer"));
            }
            Map<String, Object> schema = new LinkedHashMap<>();
            schema.put("type", "object");
            schema.put("properties", properties);
            schema.put("additionalProperties", false);
            function.put("parameters", schema);
            Map<String, Object> tool = new LinkedHashMap<>();
            tool.put("type", "function");
            tool.put("function", function);
            list.add(tool);
        }
        return list;
    }

    private String toolCallResponse(String toolName, String argumentsJson) throws Exception {
        Map<String, Object> function = new LinkedHashMap<>();
        function.put("name", toolName);
        function.put("arguments", argumentsJson);
        Map<String, Object> toolCall = new LinkedHashMap<>();
        toolCall.put("id", "call_1");
        toolCall.put("type", "function");
        toolCall.put("function", function);
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("role", "assistant");
        message.put("tool_calls", List.of(toolCall));
        Map<String, Object> choice = new LinkedHashMap<>();
        choice.put("index", 0);
        choice.put("message", message);
        choice.put("finish_reason", "tool_calls");
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("id", "chatcmpl-decision-1");
        response.put("model", "mock-model");
        response.put("choices", List.of(choice));
        return objectMapper.writeValueAsString(response);
    }

    private HttpServer startStub(String responseBody, int status, long delayMs,
                                 AtomicReference<String> lastAuth, AtomicReference<String> lastBody, AtomicInteger hits) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            hits.incrementAndGet();
            lastAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            lastBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (delayMs > 0) {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            try {
                byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            } catch (IOException ignored) {
                // 客户端超时断开时写响应会失败，测试桩忽略即可。
            } finally {
                exchange.close();
            }
        });
        server.start();
        return server;
    }

    private String login() throws Exception {
        HttpResponse<String> response = send("POST", "/api/auth/login", null,
                Map.of("username", "admin", "password", "admin123"));
        assertThat(response.statusCode()).isEqualTo(200);
        return (String) data(response).get("token");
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
