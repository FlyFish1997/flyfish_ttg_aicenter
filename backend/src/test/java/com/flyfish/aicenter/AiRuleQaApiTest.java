package com.flyfish.aicenter;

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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * /v2/rule-qa 的真实 HTTP 集成测试：随机端口、真实安全过滤器链、内存 H2、
 * 本机 JDK HttpServer 作模型上游桩。规则问答专用超时在测试里设为 500ms，以便真实验证 50400。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:aicenter-rule-qa-test;DB_CLOSE_DELAY=-1",
        "app.admin.username=admin",
        "app.admin.password=admin123",
        "app.security.field-key=test-field-key-for-aicenter-0123456789abcdef",
        "app.rule-qa.timeout-ms=500"
})
class AiRuleQaApiTest {

    private static final String SECRET_QUESTION = "角色死亡后，他身上的装备会去哪里？";
    private static final String CHUNK_1_TEXT = "秘密片段甲：角色死亡后，其携带的装备掉落在死亡位置。";
    private static final String CHUNK_2_TEXT = "秘密片段乙：死亡不会触发额外掉落。";
    private static final String MODEL_ANSWER = "秘密回答：装备留在死亡位置。";
    private static final String MODEL_ONLY_SECRET = "不应落日志的模型原文与回答";

    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbc;

    private final HttpClient http = HttpClient.newHttpClient();
    private int requestSeq = 0;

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

    // ============================================================ 规则问答默认模型

    @Test
    void ruleQaDefaultModelIsUniqueIndependentFromDecisionAndClearedWhenDisabled() throws Exception {
        String token = login();

        HttpResponse<String> first = send("POST", "/api/providers", token,
                providerBody("Provider A", "http://127.0.0.1:1/v1", true, true, false, "sk-a"));
        assertThat(first.statusCode()).isEqualTo(200);
        Map<String, Object> a = data(first);
        String aId = (String) a.get("providerId");
        assertThat(a.get("decisionDefault")).isEqualTo(true);
        assertThat(a.get("ruleQaDefault")).isEqualTo(false);

        HttpResponse<String> second = send("POST", "/api/providers", token,
                providerBody("Provider B", "http://127.0.0.1:1/v1", true, false, true, "sk-b"));
        assertThat(second.statusCode()).isEqualTo(200);
        Map<String, Object> b = data(second);
        String bId = (String) b.get("providerId");
        assertThat(b.get("ruleQaDefault")).isEqualTo(true);
        assertThat(b.get("decisionDefault")).isEqualTo(false);
        // 标记规则问答默认模型不会清除决策默认模型。
        assertThat(data(send("GET", "/api/providers/" + aId, token, null)).get("decisionDefault")).isEqualTo(true);

        HttpResponse<String> third = send("POST", "/api/providers", token,
                providerBody("Provider C", "http://127.0.0.1:1/v1", true, false, true, "sk-c"));
        assertThat(third.statusCode()).isEqualTo(200);
        Map<String, Object> c = data(third);
        String cId = (String) c.get("providerId");
        assertThat(c.get("ruleQaDefault")).isEqualTo(true);
        assertThat(data(send("GET", "/api/providers/" + bId, token, null)).get("ruleQaDefault")).isEqualTo(false);
        assertThat(data(send("GET", "/api/providers/" + aId, token, null)).get("decisionDefault")).isEqualTo(true);
        assertThat(jdbc.queryForObject("select count(*) from t_model_provider where rule_qa_default = 1", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from t_model_provider where decision_default = 1", Integer.class))
                .isEqualTo(1);

        HttpResponse<String> disabledCreate = send("POST", "/api/providers", token,
                providerBody("Provider D", "http://127.0.0.1:1/v1", false, false, true, "sk-d"));
        assertThat(disabledCreate.statusCode()).isEqualTo(400);
        assertThat(json(disabledCreate).get("code")).isEqualTo(40000);
        assertThat(json(disabledCreate).get("message").toString()).contains("规则问答默认模型");

        // 停用规则问答默认模型：未显式传 ruleQaDefault 时自动清除标记，且不影响决策默认模型。
        Map<String, Object> disableC = providerBody("Provider C", "http://127.0.0.1:1/v1", false, false, null, "sk-c");
        disableC.remove("ruleQaDefault");
        HttpResponse<String> disabled = send("PUT", "/api/providers/" + cId, token, disableC);
        assertThat(disabled.statusCode()).isEqualTo(200);
        assertThat(data(disabled).get("ruleQaDefault")).isEqualTo(false);
        assertThat(jdbc.queryForObject("select count(*) from t_model_provider where rule_qa_default = 1", Integer.class))
                .isZero();
        assertThat(data(send("GET", "/api/providers/" + aId, token, null)).get("decisionDefault")).isEqualTo(true);

        // 停用状态显式设 true 返回 40000。
        Map<String, Object> conflict = providerBody("Provider C", "http://127.0.0.1:1/v1", false, false, true, "sk-c");
        HttpResponse<String> conflictResponse = send("PUT", "/api/providers/" + cId, token, conflict);
        assertThat(conflictResponse.statusCode()).isEqualTo(400);
        assertThat(json(conflictResponse).get("code")).isEqualTo(40000);
        assertThat(json(conflictResponse).get("message").toString()).contains("规则问答默认模型");

        // 重新启用并设回规则问答默认模型。
        HttpResponse<String> reEnabled = send("PUT", "/api/providers/" + cId, token,
                providerBody("Provider C", "http://127.0.0.1:1/v1", true, false, true, "sk-c"));
        assertThat(reEnabled.statusCode()).isEqualTo(200);
        assertThat(data(reEnabled).get("ruleQaDefault")).isEqualTo(true);

        // 切换决策默认模型到 B（不传 ruleQaDefault，保留 B 原值 false），C 的规则问答默认标记不受影响。
        Map<String, Object> makeBDecisionDefault = providerBody("Provider B", "http://127.0.0.1:1/v1", true, true, null, "sk-b");
        makeBDecisionDefault.remove("ruleQaDefault");
        HttpResponse<String> switchedDecision = send("PUT", "/api/providers/" + bId, token, makeBDecisionDefault);
        assertThat(switchedDecision.statusCode()).isEqualTo(200);
        assertThat(data(switchedDecision).get("decisionDefault")).isEqualTo(true);
        assertThat(data(switchedDecision).get("ruleQaDefault")).isEqualTo(false);
        assertThat(data(send("GET", "/api/providers/" + cId, token, null)).get("ruleQaDefault")).isEqualTo(true);
        assertThat(data(send("GET", "/api/providers/" + aId, token, null)).get("decisionDefault")).isEqualTo(false);

        // 切换规则问答默认模型到 A，B 的决策默认标记不受影响。
        Map<String, Object> makeARuleQaDefault = providerBody("Provider A", "http://127.0.0.1:1/v1", true, null, true, "sk-a");
        makeARuleQaDefault.remove("decisionDefault");
        HttpResponse<String> switchedRuleQa = send("PUT", "/api/providers/" + aId, token, makeARuleQaDefault);
        assertThat(switchedRuleQa.statusCode()).isEqualTo(200);
        assertThat(data(switchedRuleQa).get("ruleQaDefault")).isEqualTo(true);
        assertThat(data(switchedRuleQa).get("decisionDefault")).isEqualTo(false);
        assertThat(data(send("GET", "/api/providers/" + cId, token, null)).get("ruleQaDefault")).isEqualTo(false);
        assertThat(data(send("GET", "/api/providers/" + bId, token, null)).get("decisionDefault")).isEqualTo(true);
        assertThat(jdbc.queryForObject("select count(*) from t_model_provider where rule_qa_default = 1", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from t_model_provider where decision_default = 1", Integer.class))
                .isEqualTo(1);
    }

    // ============================================================ 成功、提示词与日志

    @Test
    void successWithApiTokenSendsPromptWithQuestionAndChunksAndLogsMetadataOnly() throws Exception {
        String modelContent = modelJson(true, MODEL_ANSWER, List.of("RB-06-01"), List.of("RB-07-02"));
        Map<String, Object> usage = new LinkedHashMap<>();
        usage.put("prompt_tokens", 120);
        usage.put("completion_tokens", 30);
        usage.put("total_tokens", 150);
        AtomicReference<String> upstreamAuth = new AtomicReference<>();
        AtomicReference<String> upstreamBody = new AtomicReference<>();
        AtomicInteger hits = new AtomicInteger();
        HttpServer stub = startStub(chatEnvelope(modelContent, usage), 200, 0, upstreamAuth, upstreamBody, hits);
        try {
            String adminToken = login();
            String apiKey = "sk-rule-qa-success-key-8899";
            createRuleQaProvider(adminToken, stub, "Rule QA Model", apiKey);
            String adminId = (String) data(send("GET", "/api/auth/me", adminToken, null)).get("userId");

            HttpResponse<String> tokenCreated = send("POST", "/api/auth/tokens", adminToken,
                    Map.of("name", "PRD 规则问答"));
            assertThat(tokenCreated.statusCode()).isEqualTo(200);
            String apiToken = (String) data(tokenCreated).get("token");
            assertThat(apiToken).startsWith("aic_");

            String requestId = nextRequestId("success");
            HttpResponse<String> response = send("POST", "/v2/rule-qa", apiToken, validRequest(requestId, SECRET_QUESTION));
            assertThat(response.statusCode()).isEqualTo(200);
            Map<String, Object> body = json(response);
            assertThat(body.get("code")).isEqualTo(0);
            Map<String, Object> data = data(response);
            assertThat(data.keySet()).containsExactlyInAnyOrder("protocolVersion", "requestId", "answerable",
                    "answer", "citations", "candidateChapterIds");
            assertThat(data.get("protocolVersion")).isEqualTo("1.0");
            assertThat(data.get("requestId")).isEqualTo(requestId);
            assertThat(data.get("answerable")).isEqualTo(true);
            assertThat(data.get("answer")).isEqualTo(MODEL_ANSWER);
            assertThat(data.get("citations")).isEqualTo(List.of("RB-06-01"));
            // answerable=true 时候选章节固定返回空数组，即使模型给了值。
            assertThat(data.get("candidateChapterIds")).isEqualTo(List.of());
            assertThat(response.body()).doesNotContain(apiKey).doesNotContain("promptTokens")
                    .doesNotContain("completionTokens").doesNotContain("totalTokens")
                    .doesNotContain("replyPreview").doesNotContain("logId").doesNotContain("【规则书】");

            assertThat(hits.get()).isEqualTo(1);
            assertThat(upstreamAuth.get()).isEqualTo("Bearer " + apiKey);
            Map<String, Object> sent = parse(upstreamBody.get());
            assertThat(sent.get("model")).isEqualTo("mock-model");
            assertThat(sent.get("stream")).isEqualTo(false);
            assertThat(sent).doesNotContainKey("tools");
            List<?> messages = (List<?>) sent.get("messages");
            assertThat(messages).hasSize(1);
            Map<?, ?> message = (Map<?, ?>) messages.get(0);
            assertThat(message.get("role")).isEqualTo("user");
            String prompt = (String) message.get("content");
            assertThat(prompt).contains("ruleBookId：RB-001", "bookName：灰港规则书", "edition：2026版");
            assertThat(prompt).contains("chunkId：chunk-1", "ruleChapterId：RB-06-01", CHUNK_1_TEXT);
            assertThat(prompt).contains("chunkId：chunk-2", "ruleChapterId：RB-07-02", CHUNK_2_TEXT);
            assertThat(prompt).contains("【用户问题】\n" + SECRET_QUESTION);
            assertThat(prompt).contains("只输出一个合法的 JSON 对象", "\"answerable\":true", "\"citations\"",
                    "\"candidateChapterIds\"", "不得编造");
            assertThat(upstreamBody.get()).doesNotContain(apiToken).doesNotContain(apiKey);

            HttpResponse<String> logsResponse = send("GET",
                    "/api/call-logs?scene=RULE_QA&success=true&page=1&size=10", adminToken, null);
            assertThat(logsResponse.statusCode()).isEqualTo(200);
            Map<String, Object> logs = data(logsResponse);
            assertThat(logs.get("total")).isEqualTo(1);
            Map<String, Object> log = firstItem(logs);
            assertThat(log.get("scene")).isEqualTo("RULE_QA");
            assertThat(log.get("providerName")).isEqualTo("Rule QA Model");
            assertThat(log.get("modelName")).isEqualTo("mock-model");
            assertThat(log.get("requestId")).isEqualTo(requestId);
            assertThat(log.get("userId")).isEqualTo(adminId);
            assertThat(log.get("success")).isEqualTo(true);
            assertThat(log.get("replyPreview")).isNull();
            assertThat(log.get("errorMessage")).isNull();
            assertThat(log.get("httpStatus")).isEqualTo(200);
            assertThat(log.get("promptTokens")).isEqualTo(120);
            assertThat(log.get("completionTokens")).isEqualTo(30);
            assertThat(log.get("totalTokens")).isEqualTo(150);
            assertThat(((Number) log.get("latencyMs")).longValue()).isGreaterThanOrEqualTo(0L);
            String logsBody = logsResponse.body();
            assertThat(logsBody).doesNotContain(apiKey).doesNotContain(apiToken)
                    .doesNotContain(SECRET_QUESTION).doesNotContain(CHUNK_1_TEXT).doesNotContain(CHUNK_2_TEXT)
                    .doesNotContain(MODEL_ANSWER).doesNotContain("【规则书】").doesNotContain("answerable");
            assertThat(data(send("GET", "/api/call-logs?scene=DECISION", adminToken, null)).get("total")).isEqualTo(0);
            assertThat(data(send("GET", "/api/call-logs?scene=CONNECTIVITY_TEST", adminToken, null)).get("total")).isEqualTo(0);

            // 调用日志归属当前用户，UsageService 的调用次数与 Token 统计能计入 RULE_QA。
            Map<String, Object> adminUser = findUser(adminToken, adminId);
            assertThat(adminUser.get("callCount")).isEqualTo(1);
            assertThat(adminUser.get("promptTokens")).isEqualTo(120);
            assertThat(adminUser.get("completionTokens")).isEqualTo(30);
            assertThat(adminUser.get("totalTokens")).isEqualTo(150);
        } finally {
            stub.stop(0);
        }
    }

    @Test
    void acceptsSingleLayerMarkdownJsonFence() throws Exception {
        String json = modelJson(true, MODEL_ANSWER, List.of("RB-06-01"), List.of());
        String fenced = "```json\n" + json + "\n```";
        AtomicInteger hits = new AtomicInteger();
        HttpServer stub = startStub(chatEnvelope(fenced, null), 200, 0,
                new AtomicReference<>(), new AtomicReference<>(), hits);
        try {
            String token = login();
            createRuleQaProvider(token, stub, "Fenced Model", "sk-fenced-key");
            HttpResponse<String> response = send("POST", "/v2/rule-qa", token,
                    validRequest(nextRequestId("fence"), SECRET_QUESTION));
            assertThat(response.statusCode()).isEqualTo(200);
            Map<String, Object> data = data(response);
            assertThat(data.get("answerable")).isEqualTo(true);
            assertThat(data.get("answer")).isEqualTo(MODEL_ANSWER);
            assertThat(data.get("citations")).isEqualTo(List.of("RB-06-01"));
            assertThat(hits.get()).isEqualTo(1);
        } finally {
            stub.stop(0);
        }
    }

    // ============================================================ 无依据与候选章节

    @Test
    void unanswerableReturnsEmptyAnswerCitationsAndFillsCandidatesInFirstAppearanceOrder() throws Exception {
        String modelContent = modelJson(false, MODEL_ONLY_SECRET, List.of("RB-06-01"), List.of());
        HttpServer stub = startStub(chatEnvelope(modelContent, null), 200, 0,
                new AtomicReference<>(), new AtomicReference<>(), new AtomicInteger());
        try {
            String token = login();
            createRuleQaProvider(token, stub, "No Evidence Model", "sk-no-evidence-key");
            Map<String, Object> request = validRequest(nextRequestId("no-evidence"), SECRET_QUESTION);
            request.put("chunks", chunksWithTexts(
                    new String[]{"RB-07-02", "RB-06-01", "RB-07-02"},
                    new String[]{"片段一正文", "片段二正文", "片段三正文"}));
            HttpResponse<String> response = send("POST", "/v2/rule-qa", token, request);
            assertThat(response.statusCode()).isEqualTo(200);
            Map<String, Object> data = data(response);
            assertThat(data.get("answerable")).isEqualTo(false);
            assertThat(data.get("answer")).isEqualTo("");
            assertThat(data.get("citations")).isEqualTo(List.of());
            assertThat(data.get("candidateChapterIds")).isEqualTo(List.of("RB-07-02", "RB-06-01"));
            assertThat(response.body()).doesNotContain(MODEL_ONLY_SECRET);
            Map<String, Object> log = firstItem(data(send("GET", "/api/call-logs?scene=RULE_QA", token, null)));
            assertThat(log.get("success")).isEqualTo(true);
            assertThat(log.get("replyPreview")).isNull();
            assertThat(log.get("errorMessage")).isNull();
        } finally {
            stub.stop(0);
        }
    }

    @Test
    void unanswerableKeepsValidModelCandidatesDeduplicated() throws Exception {
        String modelContent = modelJson(false, MODEL_ONLY_SECRET, List.of("INVALID-IGNORED"),
                List.of("RB-07-02", "RB-07-02", "RB-06-01"));
        HttpServer stub = startStub(chatEnvelope(modelContent, null), 200, 0,
                new AtomicReference<>(), new AtomicReference<>(), new AtomicInteger());
        try {
            String token = login();
            createRuleQaProvider(token, stub, "Candidate Model", "sk-candidate-key");
            HttpResponse<String> response = send("POST", "/v2/rule-qa", token,
                    validRequest(nextRequestId("candidates"), SECRET_QUESTION));
            assertThat(response.statusCode()).isEqualTo(200);
            Map<String, Object> data = data(response);
            assertThat(data.get("answerable")).isEqualTo(false);
            assertThat(data.get("answer")).isEqualTo("");
            assertThat(data.get("citations")).isEqualTo(List.of());
            assertThat(data.get("candidateChapterIds")).isEqualTo(List.of("RB-07-02", "RB-06-01"));
            assertThat(response.body()).doesNotContain(MODEL_ONLY_SECRET);
        } finally {
            stub.stop(0);
        }
    }

    // ============================================================ 模型输出非法、上游失败与超时

    @Test
    void invalidModelOutputsReturn50200AndLogFailureWithoutLeakingModelText() throws Exception {
        assertInvalidModelOutput(
                "{\"answerable\":true,\"answer\":\"" + MODEL_ONLY_SECRET + "\",\"citations\":[}",
                "不是合法 JSON");
        assertInvalidModelOutput(
                modelJson(true, MODEL_ANSWER, List.of(), List.of()),
                "citations 必须为非空字符串数组");
        assertInvalidModelOutput(
                modelJson(true, MODEL_ANSWER, List.of("RB-99-99"), List.of()),
                "citations 包含不在本次候选片段中的 ruleChapterId");
        assertInvalidModelOutput(
                modelJson(false, MODEL_ANSWER, List.of(), List.of("RB-99-99")),
                "candidateChapterIds 包含不在本次候选片段中的 ruleChapterId");
    }

    private void assertInvalidModelOutput(String modelContent, String expectedErrorPart) throws Exception {
        cleanBusinessTables();
        AtomicInteger hits = new AtomicInteger();
        HttpServer stub = startStub(chatEnvelope(modelContent, null), 200, 0,
                new AtomicReference<>(), new AtomicReference<>(), hits);
        try {
            String token = login();
            String apiKey = "sk-invalid-output-key";
            createRuleQaProvider(token, stub, "Invalid Output Model", apiKey);
            String adminId = (String) data(send("GET", "/api/auth/me", token, null)).get("userId");
            String requestId = nextRequestId("invalid-output");
            HttpResponse<String> response = send("POST", "/v2/rule-qa", token,
                    validRequest(requestId, SECRET_QUESTION));
            assertThat(response.statusCode()).isEqualTo(502);
            assertThat(json(response).get("code")).isEqualTo(50200);
            assertThat(json(response).get("message").toString()).contains(expectedErrorPart);
            assertThat(response.body()).doesNotContain(modelContent).doesNotContain(apiKey)
                    .doesNotContain(SECRET_QUESTION).doesNotContain(CHUNK_1_TEXT);
            assertThat(hits.get()).isEqualTo(1);

            HttpResponse<String> logsResponse = send("GET", "/api/call-logs?scene=RULE_QA&success=false", token, null);
            Map<String, Object> logs = data(logsResponse);
            assertThat(logs.get("total")).isEqualTo(1);
            Map<String, Object> log = firstItem(logs);
            assertThat(log.get("scene")).isEqualTo("RULE_QA");
            assertThat(log.get("providerName")).isEqualTo("Invalid Output Model");
            assertThat(log.get("modelName")).isEqualTo("mock-model");
            assertThat(log.get("requestId")).isEqualTo(requestId);
            assertThat(log.get("userId")).isEqualTo(adminId);
            assertThat(log.get("success")).isEqualTo(false);
            assertThat(log.get("httpStatus")).isEqualTo(200);
            assertThat(log.get("replyPreview")).isNull();
            assertThat(log.get("errorMessage").toString()).contains(expectedErrorPart);
            assertThat(((Number) log.get("latencyMs")).longValue()).isGreaterThanOrEqualTo(0L);
            String logsBody = logsResponse.body();
            assertThat(logsBody).doesNotContain(apiKey).doesNotContain(SECRET_QUESTION)
                    .doesNotContain(CHUNK_1_TEXT).doesNotContain(CHUNK_2_TEXT)
                    .doesNotContain(MODEL_ANSWER).doesNotContain(MODEL_ONLY_SECRET);
        } finally {
            stub.stop(0);
        }
    }

    @Test
    void upstreamNon2xxReturns50200WithUpstreamStatusAndFailureLog() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        String upstreamSecret = "upstream-error-body-should-not-be-logged";
        HttpServer stub = startStub("{\"error\":\"" + upstreamSecret + "\"}", 500, 0,
                new AtomicReference<>(), new AtomicReference<>(), hits);
        try {
            String token = login();
            String apiKey = "sk-upstream-500-key";
            createRuleQaProvider(token, stub, "Upstream 500 Model", apiKey);
            String adminId = (String) data(send("GET", "/api/auth/me", token, null)).get("userId");
            String requestId = nextRequestId("upstream-500");
            HttpResponse<String> response = send("POST", "/v2/rule-qa", token,
                    validRequest(requestId, SECRET_QUESTION));
            assertThat(response.statusCode()).isEqualTo(502);
            assertThat(json(response).get("code")).isEqualTo(50200);
            assertThat(json(response).get("message").toString()).contains("HTTP 500");
            assertThat(response.body()).doesNotContain(apiKey).doesNotContain(upstreamSecret);
            assertThat(hits.get()).isEqualTo(1);

            HttpResponse<String> logsResponse = send("GET", "/api/call-logs?scene=RULE_QA&success=false", token, null);
            Map<String, Object> log = firstItem(data(logsResponse));
            assertThat(log.get("scene")).isEqualTo("RULE_QA");
            assertThat(log.get("providerName")).isEqualTo("Upstream 500 Model");
            assertThat(log.get("modelName")).isEqualTo("mock-model");
            assertThat(log.get("requestId")).isEqualTo(requestId);
            assertThat(log.get("userId")).isEqualTo(adminId);
            assertThat(log.get("success")).isEqualTo(false);
            assertThat(log.get("httpStatus")).isEqualTo(500);
            assertThat(log.get("promptTokens")).isNull();
            assertThat(log.get("totalTokens")).isNull();
            assertThat(log.get("errorMessage").toString()).contains("HTTP 500");
            assertThat(logsResponse.body()).doesNotContain(apiKey).doesNotContain(upstreamSecret)
                    .doesNotContain(SECRET_QUESTION).doesNotContain(CHUNK_1_TEXT);
        } finally {
            stub.stop(0);
        }
    }

    @Test
    void ruleQaModelTimeoutReturns50400AndLogsFailure() throws Exception {
        String modelContent = modelJson(true, MODEL_ANSWER, List.of("RB-06-01"), List.of());
        AtomicInteger hits = new AtomicInteger();
        // 规则问答专用超时 500ms；模型服务自身 timeoutMs 为 5000ms，验证没有混用。
        HttpServer stub = startStub(chatEnvelope(modelContent, null), 200, 1600,
                new AtomicReference<>(), new AtomicReference<>(), hits);
        try {
            String token = login();
            createRuleQaProvider(token, stub, "Slow Rule QA Model", "sk-timeout-key");
            String requestId = nextRequestId("timeout");
            long started = System.nanoTime();
            HttpResponse<String> response = send("POST", "/v2/rule-qa", token,
                    validRequest(requestId, SECRET_QUESTION));
            long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
            assertThat(response.statusCode()).isEqualTo(504);
            assertThat(json(response).get("code")).isEqualTo(50400);
            assertThat(json(response).get("message").toString()).contains("超时");
            assertThat(elapsedMs).isLessThan(1500L);
            assertThat(hits.get()).isEqualTo(1);

            HttpResponse<String> logsResponse = send("GET", "/api/call-logs?scene=RULE_QA&success=false", token, null);
            Map<String, Object> log = firstItem(data(logsResponse));
            assertThat(log.get("scene")).isEqualTo("RULE_QA");
            assertThat(log.get("providerName")).isEqualTo("Slow Rule QA Model");
            assertThat(log.get("requestId")).isEqualTo(requestId);
            assertThat(log.get("success")).isEqualTo(false);
            assertThat(log.get("httpStatus")).isNull();
            assertThat(log.get("errorMessage").toString()).contains("超时");
            assertThat(log.get("replyPreview")).isNull();
            assertThat(logsResponse.body()).doesNotContain("sk-timeout-key")
                    .doesNotContain(SECRET_QUESTION).doesNotContain(CHUNK_1_TEXT)
                    .doesNotContain(MODEL_ANSWER);
        } finally {
            stub.stop(0);
        }
    }

    // ============================================================ 未配置、密钥坏、额度、鉴权、请求校验

    @Test
    void missingRuleQaDefaultReturns50300WithoutUsingDecisionDefault() throws Exception {
        String modelContent = modelJson(true, MODEL_ANSWER, List.of("RB-06-01"), List.of());
        AtomicInteger hits = new AtomicInteger();
        HttpServer stub = startStub(chatEnvelope(modelContent, null), 200, 0,
                new AtomicReference<>(), new AtomicReference<>(), hits);
        try {
            String token = login();
            String apiKey = "sk-decision-only-key";
            HttpResponse<String> created = send("POST", "/api/providers", token,
                    providerBody("Decision Only Model", baseUrl(stub), true, true, false, apiKey));
            assertThat(created.statusCode()).isEqualTo(200);
            assertThat(data(created).get("decisionDefault")).isEqualTo(true);
            assertThat(data(created).get("ruleQaDefault")).isEqualTo(false);
            String adminId = (String) data(send("GET", "/api/auth/me", token, null)).get("userId");
            String requestId = nextRequestId("no-default");

            HttpResponse<String> response = send("POST", "/v2/rule-qa", token,
                    validRequest(requestId, SECRET_QUESTION));
            assertThat(response.statusCode()).isEqualTo(503);
            assertThat(json(response).get("code")).isEqualTo(50300);
            assertThat(json(response).get("message").toString()).contains("未配置可用的规则问答默认模型");
            assertThat(hits.get()).isZero();
            assertThat(response.body()).doesNotContain(apiKey).doesNotContain(SECRET_QUESTION)
                    .doesNotContain(CHUNK_1_TEXT);

            HttpResponse<String> logsResponse = send("GET", "/api/call-logs?scene=RULE_QA&success=false", token, null);
            Map<String, Object> logs = data(logsResponse);
            assertThat(logs.get("total")).isEqualTo(1);
            Map<String, Object> log = firstItem(logs);
            assertThat(log.get("scene")).isEqualTo("RULE_QA");
            assertThat(log.get("providerId")).isNull();
            assertThat(log.get("providerName")).isNull();
            assertThat(log.get("modelName")).isNull();
            assertThat(log.get("requestId")).isEqualTo(requestId);
            assertThat(log.get("userId")).isEqualTo(adminId);
            assertThat(log.get("success")).isEqualTo(false);
            assertThat(log.get("httpStatus")).isNull();
            assertThat(log.get("replyPreview")).isNull();
            assertThat(log.get("errorMessage").toString()).contains("未配置可用的规则问答默认模型");
            assertThat(log.get("latencyMs")).isNotNull();
            assertThat(logsResponse.body()).doesNotContain(apiKey).doesNotContain(SECRET_QUESTION)
                    .doesNotContain(CHUNK_1_TEXT).doesNotContain(CHUNK_2_TEXT).doesNotContain(MODEL_ANSWER);
        } finally {
            stub.stop(0);
        }
    }

    @Test
    void undecryptableRuleQaDefaultKeyReturns50300AndLogsFailure() throws Exception {
        String modelContent = modelJson(true, MODEL_ANSWER, List.of("RB-06-01"), List.of());
        AtomicInteger hits = new AtomicInteger();
        HttpServer stub = startStub(chatEnvelope(modelContent, null), 200, 0,
                new AtomicReference<>(), new AtomicReference<>(), hits);
        try {
            String token = login();
            String apiKey = "sk-key-to-corrupt";
            String providerId = createRuleQaProvider(token, stub, "Broken Key Model", apiKey);
            jdbc.update("update t_model_provider set api_key_cipher = ? where provider_id = ?",
                    "!!not-valid-base64!!", providerId);
            String adminId = (String) data(send("GET", "/api/auth/me", token, null)).get("userId");
            String requestId = nextRequestId("bad-key");

            HttpResponse<String> response = send("POST", "/v2/rule-qa", token,
                    validRequest(requestId, SECRET_QUESTION));
            assertThat(response.statusCode()).isEqualTo(503);
            assertThat(json(response).get("code")).isEqualTo(50300);
            assertThat(json(response).get("message").toString()).contains("密钥无法解密");
            assertThat(hits.get()).isZero();
            assertThat(response.body()).doesNotContain(apiKey).doesNotContain("!!not-valid-base64!!")
                    .doesNotContain(SECRET_QUESTION).doesNotContain(CHUNK_1_TEXT);

            HttpResponse<String> logsResponse = send("GET", "/api/call-logs?scene=RULE_QA&success=false", token, null);
            Map<String, Object> logs = data(logsResponse);
            assertThat(logs.get("total")).isEqualTo(1);
            Map<String, Object> log = firstItem(logs);
            assertThat(log.get("scene")).isEqualTo("RULE_QA");
            assertThat(log.get("providerName")).isEqualTo("Broken Key Model");
            assertThat(log.get("modelName")).isEqualTo("mock-model");
            assertThat(log.get("requestId")).isEqualTo(requestId);
            assertThat(log.get("userId")).isEqualTo(adminId);
            assertThat(log.get("success")).isEqualTo(false);
            assertThat(log.get("httpStatus")).isNull();
            assertThat(log.get("replyPreview")).isNull();
            assertThat(log.get("errorMessage").toString()).contains("密钥无法解密");
            assertThat(log.get("latencyMs")).isNotNull();
            assertThat(logsResponse.body()).doesNotContain(apiKey).doesNotContain("!!not-valid-base64!!")
                    .doesNotContain(SECRET_QUESTION).doesNotContain(CHUNK_1_TEXT)
                    .doesNotContain(CHUNK_2_TEXT).doesNotContain(MODEL_ANSWER);
        } finally {
            stub.stop(0);
        }
    }

    @Test
    void exhaustedQuotaReturns42900WithoutCallingUpstreamOrWritingLog() throws Exception {
        String modelContent = modelJson(true, MODEL_ANSWER, List.of("RB-06-01"), List.of());
        Map<String, Object> usage150 = new LinkedHashMap<>();
        usage150.put("prompt_tokens", 100);
        usage150.put("completion_tokens", 50);
        usage150.put("total_tokens", 150);
        AtomicInteger hits = new AtomicInteger();
        HttpServer stub = startStub(chatEnvelope(modelContent, usage150), 200, 0,
                new AtomicReference<>(), new AtomicReference<>(), hits);
        try {
            String adminToken = login();
            createRuleQaProvider(adminToken, stub, "Quota Rule QA Model", "sk-quota-rule-qa");
            String userId = "prd_rule_qa_quota_user";
            assertThat(send("POST", "/api/admin/users", adminToken,
                    Map.of("userId", userId, "displayName", "规则问答额度测试用户")).statusCode()).isEqualTo(200);
            String userLogin = (String) data(send("POST", "/api/auth/login", null,
                    Map.of("username", userId, "password", userId))).get("token");
            String userApiToken = (String) data(send("POST", "/api/auth/tokens", userLogin,
                    Map.of("name", "rule-qa-quota"))).get("token");
            assertThat(send("PUT", "/api/admin/users/" + userId + "/quota", adminToken,
                    Map.of("callLimit", 1, "tokenLimit", 1000)).statusCode()).isEqualTo(200);

            HttpResponse<String> first = send("POST", "/v2/rule-qa", userApiToken,
                    validRequest(nextRequestId("quota-first"), SECRET_QUESTION));
            assertThat(first.statusCode()).isEqualTo(200);
            assertThat(hits.get()).isEqualTo(1);
            Map<String, Object> userRow = findUser(adminToken, userId);
            assertThat(userRow.get("callCount")).isEqualTo(1);
            assertThat(userRow.get("totalTokens")).isEqualTo(150);
            Map<String, Object> log = firstItem(data(send("GET", "/api/call-logs?userId=" + userId, adminToken, null)));
            assertThat(log.get("scene")).isEqualTo("RULE_QA");
            assertThat(log.get("userId")).isEqualTo(userId);

            // 调用次数额度已满：拒绝、不访问上游、不新增日志。
            HttpResponse<String> callLimited = send("POST", "/v2/rule-qa", userApiToken,
                    validRequest(nextRequestId("quota-call-limited"), SECRET_QUESTION));
            assertThat(callLimited.statusCode()).isEqualTo(429);
            assertThat(json(callLimited).get("code")).isEqualTo(42900);
            assertThat(json(callLimited).get("message").toString()).contains("调用次数额度已用尽");
            assertThat(hits.get()).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from t_ai_call_log where user_id = ?",
                    Integer.class, userId)).isEqualTo(1);

            // 放开次数、把 Token 上限降到已用量以下：Token 额度拒绝；仍不访问上游、不新增日志。
            Map<String, Object> quota = new LinkedHashMap<>();
            quota.put("callLimit", null);
            quota.put("tokenLimit", 100);
            assertThat(send("PUT", "/api/admin/users/" + userId + "/quota", adminToken, quota).statusCode())
                    .isEqualTo(200);
            HttpResponse<String> tokenLimited = send("POST", "/v2/rule-qa", userApiToken,
                    validRequest(nextRequestId("quota-token-limited"), SECRET_QUESTION));
            assertThat(tokenLimited.statusCode()).isEqualTo(429);
            assertThat(json(tokenLimited).get("code")).isEqualTo(42900);
            assertThat(json(tokenLimited).get("message").toString()).contains("Token 用量额度已用尽");
            assertThat(hits.get()).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from t_ai_call_log where user_id = ?",
                    Integer.class, userId)).isEqualTo(1);
        } finally {
            stub.stop(0);
        }
    }

    @Test
    void invalidOrMissingTokenReturns40100() throws Exception {
        Map<String, Object> request = validRequest(nextRequestId("auth"), SECRET_QUESTION);
        HttpResponse<String> anonymous = send("POST", "/v2/rule-qa", null, request);
        assertThat(anonymous.statusCode()).isEqualTo(401);
        assertThat(json(anonymous).get("code")).isEqualTo(40100);

        HttpResponse<String> invalid = send("POST", "/v2/rule-qa", "not-a-real-token", request);
        assertThat(invalid.statusCode()).isEqualTo(401);
        assertThat(json(invalid).get("code")).isEqualTo(40100);

        assertThat(jdbc.queryForObject("select count(*) from t_ai_call_log", Integer.class)).isZero();
    }

    @Test
    void requestValidationRejectsBadPayloadsWith40000BeforeCallingUpstreamOrLogging() throws Exception {
        String modelContent = modelJson(true, MODEL_ANSWER, List.of("RB-06-01"), List.of());
        AtomicInteger hits = new AtomicInteger();
        HttpServer stub = startStub(chatEnvelope(modelContent, null), 200, 0,
                new AtomicReference<>(), new AtomicReference<>(), hits);
        try {
            String token = login();
            createRuleQaProvider(token, stub, "Validation Model", "sk-validation-key");

            Map<String, Object> wrongVersion = validRequest(nextRequestId("bad"), SECRET_QUESTION);
            wrongVersion.put("protocolVersion", "2.0");
            assertBadRequest(token, wrongVersion, "protocolVersion");

            Map<String, Object> missingVersion = validRequest(nextRequestId("bad"), SECRET_QUESTION);
            missingVersion.remove("protocolVersion");
            assertBadRequest(token, missingVersion, "protocolVersion");

            Map<String, Object> numericVersion = validRequest(nextRequestId("bad"), SECRET_QUESTION);
            numericVersion.put("protocolVersion", 1);
            assertBadRequest(token, numericVersion, "protocolVersion");

            Map<String, Object> emptyChunks = validRequest(nextRequestId("bad"), SECRET_QUESTION);
            emptyChunks.put("chunks", List.of());
            assertBadRequest(token, emptyChunks, "chunks");

            Map<String, Object> missingChunks = validRequest(nextRequestId("bad"), SECRET_QUESTION);
            missingChunks.remove("chunks");
            assertBadRequest(token, missingChunks, "chunks");

            Map<String, Object> tooManyChunks = validRequest(nextRequestId("bad"), SECRET_QUESTION);
            tooManyChunks.put("chunks", chunksWithTexts(new String[]{
                    "RB-01", "RB-02", "RB-03", "RB-04", "RB-05", "RB-06",
                    "RB-07", "RB-08", "RB-09", "RB-10", "RB-11", "RB-12", "RB-13"
            }, new String[]{"正文", "正文", "正文", "正文", "正文", "正文",
                    "正文", "正文", "正文", "正文", "正文", "正文", "正文"}));
            assertBadRequest(token, tooManyChunks, "chunks");

            Map<String, Object> invalidChunkMissingId = validRequest(nextRequestId("bad"), SECRET_QUESTION);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> missingIdChunks = (List<Map<String, Object>>) invalidChunkMissingId.get("chunks");
            missingIdChunks.get(0).remove("chunkId");
            assertBadRequest(token, invalidChunkMissingId, "chunks[0].chunkId");

            Map<String, Object> blankText = validRequest(nextRequestId("bad"), SECRET_QUESTION);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> blankTextChunks = (List<Map<String, Object>>) blankText.get("chunks");
            blankTextChunks.get(0).put("text", "   ");
            assertBadRequest(token, blankText, "chunks[0].text");

            Map<String, Object> nonObjectChunk = validRequest(nextRequestId("bad"), SECRET_QUESTION);
            nonObjectChunk.put("chunks", List.of("not-an-object"));
            assertBadRequest(token, nonObjectChunk, "chunks[0]");

            Map<String, Object> duplicateChunkId = validRequest(nextRequestId("bad"), SECRET_QUESTION);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> duplicateChunks = (List<Map<String, Object>>) duplicateChunkId.get("chunks");
            duplicateChunks.get(1).put("chunkId", "chunk-1");
            assertBadRequest(token, duplicateChunkId, "chunks[1].chunkId");

            Map<String, Object> longRequestId = validRequest("r".repeat(65), SECRET_QUESTION);
            assertBadRequest(token, longRequestId, "requestId");

            Map<String, Object> blankRequestId = validRequest("   ", SECRET_QUESTION);
            assertBadRequest(token, blankRequestId, "requestId");

            Map<String, Object> longQuestion = validRequest(nextRequestId("bad"), "问".repeat(501));
            assertBadRequest(token, longQuestion, "question");

            Map<String, Object> blankQuestion = validRequest(nextRequestId("bad"), "   ");
            assertBadRequest(token, blankQuestion, "question");

            Map<String, Object> longBookName = validRequest(nextRequestId("bad"), SECRET_QUESTION);
            @SuppressWarnings("unchecked")
            Map<String, Object> book = (Map<String, Object>) longBookName.get("book");
            book.put("bookName", "书".repeat(201));
            assertBadRequest(token, longBookName, "book.bookName");

            Map<String, Object> longEdition = validRequest(nextRequestId("bad"), SECRET_QUESTION);
            @SuppressWarnings("unchecked")
            Map<String, Object> editionBook = (Map<String, Object>) longEdition.get("book");
            editionBook.put("edition", "版".repeat(65));
            assertBadRequest(token, longEdition, "book.edition");

            Map<String, Object> missingBook = validRequest(nextRequestId("bad"), SECRET_QUESTION);
            missingBook.remove("book");
            assertBadRequest(token, missingBook, "book");

            Map<String, Object> longChunkText = validRequest(nextRequestId("bad"), SECRET_QUESTION);
            longChunkText.put("chunks", chunksWithTexts(new String[]{"RB-06-01"}, new String[]{"字".repeat(2001)}));
            assertBadRequest(token, longChunkText, "chunks[0].text");

            Map<String, Object> totalTextTooLong = validRequest(nextRequestId("bad"), SECRET_QUESTION);
            totalTextTooLong.put("chunks", chunksWithTexts(
                    new String[]{"RB-01", "RB-02", "RB-03", "RB-04", "RB-05", "RB-06", "RB-07"},
                    new String[]{"字".repeat(1900), "字".repeat(1900), "字".repeat(1900), "字".repeat(1900),
                            "字".repeat(1900), "字".repeat(1900), "字".repeat(1900)}));
            assertBadRequest(token, totalTextTooLong, "字符总数");

            assertThat(hits.get()).isZero();
            assertThat(jdbc.queryForObject("select count(*) from t_ai_call_log", Integer.class)).isZero();
        } finally {
            stub.stop(0);
        }
    }

    private void assertBadRequest(String token, Map<String, Object> body, String expectedMessagePart) throws Exception {
        HttpResponse<String> response = send("POST", "/v2/rule-qa", token, body);
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(json(response).get("code")).isEqualTo(40000);
        assertThat(json(response).get("message").toString()).contains(expectedMessagePart);
        assertThat(response.body()).doesNotContain(SECRET_QUESTION).doesNotContain(CHUNK_1_TEXT);
    }

    // ============================================================ 测试夹具

    private String nextRequestId(String tag) {
        requestSeq++;
        return "req-rule-qa-" + tag + "-" + requestSeq;
    }

    private Map<String, Object> validRequest(String requestId, String question) {
        Map<String, Object> book = new LinkedHashMap<>();
        book.put("ruleBookId", "RB-001");
        book.put("bookName", "灰港规则书");
        book.put("edition", "2026版");
        List<Map<String, Object>> chunks = new ArrayList<>();
        chunks.add(chunk("chunk-1", "RB-06-01", "第一章", "回合与行动顺序",
                "第六卷", "战斗与行动", CHUNK_1_TEXT));
        chunks.add(chunk("chunk-2", "RB-07-02", "第二章", "死亡与遗物",
                "第七卷", "物品与装备", CHUNK_2_TEXT));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("protocolVersion", "1.0");
        body.put("requestId", requestId);
        body.put("question", question);
        body.put("book", book);
        body.put("chunks", chunks);
        return body;
    }

    private List<Map<String, Object>> chunksWithTexts(String[] chapterIds, String[] texts) {
        List<Map<String, Object>> chunks = new ArrayList<>();
        for (int i = 0; i < chapterIds.length; i++) {
            chunks.add(chunk("chunk-" + (i + 1), chapterIds[i], "第" + (i + 1) + "章", "测试章节",
                    "第一卷", "测试卷", texts[i]));
        }
        return chunks;
    }

    private Map<String, Object> chunk(String chunkId, String chapterId, String chapterNo, String chapterTitle,
                                      String volumeNo, String volumeTitle, String text) {
        Map<String, Object> chunk = new LinkedHashMap<>();
        chunk.put("chunkId", chunkId);
        chunk.put("ruleChapterId", chapterId);
        chunk.put("chapterNo", chapterNo);
        chunk.put("chapterTitle", chapterTitle);
        chunk.put("volumeNo", volumeNo);
        chunk.put("volumeTitle", volumeTitle);
        chunk.put("text", text);
        return chunk;
    }

    private String modelJson(boolean answerable, String answer, List<String> citations,
                             List<String> candidateChapterIds) throws Exception {
        Map<String, Object> model = new LinkedHashMap<>();
        model.put("answerable", answerable);
        model.put("answer", answer);
        model.put("citations", citations);
        model.put("candidateChapterIds", candidateChapterIds);
        return objectMapper.writeValueAsString(model);
    }

    private String chatEnvelope(String content, Map<String, Object> usage) throws Exception {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("role", "assistant");
        message.put("content", content);
        Map<String, Object> choice = new LinkedHashMap<>();
        choice.put("index", 0);
        choice.put("message", message);
        choice.put("finish_reason", "stop");
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("id", "chatcmpl-rule-qa");
        response.put("model", "mock-model");
        response.put("choices", List.of(choice));
        if (usage != null) {
            response.put("usage", usage);
        }
        return objectMapper.writeValueAsString(response);
    }

    private String createRuleQaProvider(String token, HttpServer stub, String name, String apiKey) throws Exception {
        HttpResponse<String> created = send("POST", "/api/providers", token,
                providerBody(name, baseUrl(stub), true, false, true, apiKey));
        assertThat(created.statusCode()).isEqualTo(200);
        Map<String, Object> view = data(created);
        assertThat(view.get("ruleQaDefault")).isEqualTo(true);
        assertThat(view.get("decisionDefault")).isEqualTo(false);
        return (String) view.get("providerId");
    }

    private static String baseUrl(HttpServer stub) {
        return "http://127.0.0.1:" + stub.getAddress().getPort() + "/v1";
    }

    private Map<String, Object> providerBody(String name, String baseUrl, boolean enabled,
                                             Boolean decisionDefault, Boolean ruleQaDefault, String apiKey) {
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
        if (ruleQaDefault != null) {
            body.put("ruleQaDefault", ruleQaDefault);
        }
        body.put("remark", "规则问答集成测试");
        return body;
    }

    private HttpServer startStub(String responseBody, int status, long delayMs,
                                 AtomicReference<String> lastAuth, AtomicReference<String> lastBody,
                                 AtomicInteger hits) throws IOException {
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

    @SuppressWarnings("unchecked")
    private Map<String, Object> findUser(String adminToken, String userId) throws Exception {
        HttpResponse<String> response = send("GET", "/api/admin/users", adminToken, null);
        assertThat(response.statusCode()).isEqualTo(200);
        List<Map<String, Object>> users = (List<Map<String, Object>>) json(response).get("data");
        return users.stream().filter(u -> userId.equals(u.get("userId"))).findFirst().orElseThrow();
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
