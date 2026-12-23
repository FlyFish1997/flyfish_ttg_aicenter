package com.flyfish.aicenter.ruleqa;

import com.flyfish.aicenter.auth.AdminUserEntity;
import com.flyfish.aicenter.auth.AuthService;
import com.flyfish.aicenter.calllog.AiCallLogEntity;
import com.flyfish.aicenter.calllog.AiCallLogRepository;
import com.flyfish.aicenter.common.BizException;
import com.flyfish.aicenter.common.ErrorCode;
import com.flyfish.aicenter.common.Ids;
import com.flyfish.aicenter.config.RuleQaProperties;
import com.flyfish.aicenter.provider.ModelProviderEntity;
import com.flyfish.aicenter.provider.OpenAiCompatibleClient;
import com.flyfish.aicenter.provider.ProviderService;
import com.flyfish.aicenter.provider.TextChatOutcome;
import com.flyfish.aicenter.usage.UsageService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 规则问答接口 /v2/rule-qa 的编排：严格校验请求 → 用户额度闸门 → 渲染提示词 →
 * 读取规则问答默认模型 → 纯文本对话调用 → 解析并校验结构化输出 → 返回结果。
 * 不保存规则书、问题、切片、完整提示词、模型原文或回答；调用日志只记元数据与结果。
 */
@Service
public class RuleQaService {

    public static final String PROTOCOL_VERSION = "1.0";
    public static final String SCENE_RULE_QA = "RULE_QA";

    private final ProviderService providerService;
    private final OpenAiCompatibleClient client;
    private final PromptRenderer promptRenderer;
    private final RuleQaOutputParser outputParser;
    private final AiCallLogRepository callLogRepository;
    private final RuleQaProperties ruleQaProperties;
    private final AuthService authService;
    private final UsageService usageService;

    public RuleQaService(ProviderService providerService, OpenAiCompatibleClient client,
                         PromptRenderer promptRenderer, RuleQaOutputParser outputParser,
                         AiCallLogRepository callLogRepository, RuleQaProperties ruleQaProperties,
                         AuthService authService, UsageService usageService) {
        this.providerService = providerService;
        this.client = client;
        this.promptRenderer = promptRenderer;
        this.outputParser = outputParser;
        this.callLogRepository = callLogRepository;
        this.ruleQaProperties = ruleQaProperties;
        this.authService = authService;
        this.usageService = usageService;
    }

    public RuleQaDtos.RuleQaResult answer(Object rawBody) {
        RuleQaDtos.RuleQaRequest request = validate(rawBody);
        AdminUserEntity currentUser = authService.currentUser();
        usageService.ensureWithinQuota(currentUser);
        String userId = currentUser.getUserId();

        LinkedHashSet<String> chapterSet = new LinkedHashSet<>();
        for (RuleQaDtos.Chunk chunk : request.chunks()) {
            chapterSet.add(chunk.ruleChapterId());
        }
        Set<String> allowedChapterIds = Set.copyOf(chapterSet);
        List<String> orderedChapterIds = List.copyOf(chapterSet);
        String prompt = promptRenderer.render(request);

        long started = System.nanoTime();
        ProviderService.RuleQaTarget target;
        try {
            target = providerService.resolveRuleQaTarget();
        } catch (BizException e) {
            saveLog(userId, null, request, false, elapsedMs(started), null, e.getMessage(), null, null, null);
            throw e;
        }
        ModelProviderEntity provider = target.provider();
        if (target.keyError() != null) {
            String error = target.keyError();
            saveLog(userId, provider, request, false, elapsedMs(started), null, error, null, null, null);
            throw new BizException(ErrorCode.NOT_CONFIGURED, error, HttpStatus.SERVICE_UNAVAILABLE);
        }

        TextChatOutcome outcome;
        try {
            outcome = client.chatWithTimeout(provider, target.apiKeyPlain(), prompt,
                    ruleQaProperties.getTimeoutMs());
        } catch (RuntimeException e) {
            String error = "模型调用异常：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            saveLog(userId, provider, request, false, elapsedMs(started), null, error, null, null, null);
            throw new BizException(ErrorCode.MODEL_FAILED, error, HttpStatus.BAD_GATEWAY);
        }

        if (outcome.timedOut()) {
            String error = outcome.error() == null ? "调用模型超时" : outcome.error();
            saveLog(userId, provider, request, false, outcome.latencyMs(), null, error,
                    outcome.promptTokens(), outcome.completionTokens(), outcome.totalTokens());
            throw new BizException(ErrorCode.MODEL_TIMEOUT, error, HttpStatus.GATEWAY_TIMEOUT);
        }
        if (!outcome.success()) {
            String error = outcome.error() == null ? "模型调用失败" : outcome.error();
            saveLog(userId, provider, request, false, outcome.latencyMs(), outcome.httpStatus(), error,
                    outcome.promptTokens(), outcome.completionTokens(), outcome.totalTokens());
            throw new BizException(ErrorCode.MODEL_FAILED, error, HttpStatus.BAD_GATEWAY);
        }

        RuleQaOutputParser.ParsedOutput parsed;
        try {
            parsed = outputParser.parse(outcome.content(), allowedChapterIds, orderedChapterIds);
        } catch (BizException e) {
            saveLog(userId, provider, request, false, outcome.latencyMs(), outcome.httpStatus(), e.getMessage(),
                    outcome.promptTokens(), outcome.completionTokens(), outcome.totalTokens());
            throw e;
        } catch (RuntimeException e) {
            String error = "模型输出非法：无法解析模型输出";
            saveLog(userId, provider, request, false, outcome.latencyMs(), outcome.httpStatus(), error,
                    outcome.promptTokens(), outcome.completionTokens(), outcome.totalTokens());
            throw new BizException(ErrorCode.MODEL_FAILED, error, HttpStatus.BAD_GATEWAY);
        }

        saveLog(userId, provider, request, true, outcome.latencyMs(), outcome.httpStatus(), null,
                outcome.promptTokens(), outcome.completionTokens(), outcome.totalTokens());
        return new RuleQaDtos.RuleQaResult(PROTOCOL_VERSION, request.requestId(), parsed.answerable(),
                parsed.answer(), parsed.citations(), parsed.candidateChapterIds());
    }

    // ============================================================ 请求校验

    private static RuleQaDtos.RuleQaRequest validate(Object rawBody) {
        Map<String, Object> body = asObjectMap(rawBody, "请求体");

        Object rawVersion = body.get("protocolVersion");
        if (!(rawVersion instanceof String version)) {
            throw BizException.badRequest("protocolVersion 必填且必须为字符串");
        }
        if (!PROTOCOL_VERSION.equals(version)) {
            throw BizException.badRequest("protocolVersion 只支持 1.0");
        }

        Object rawRequestId = body.get("requestId");
        if (!(rawRequestId instanceof String requestId)) {
            throw BizException.badRequest("requestId 必填且必须为字符串");
        }
        if (requestId.strip().isEmpty()) {
            throw BizException.badRequest("requestId 去空白后不能为空");
        }
        if (codePoints(requestId) > 64) {
            throw BizException.badRequest("requestId 最长 64 字符");
        }

        String question = requireText(body.get("question"), "question", 500);
        RuleQaDtos.Book book = parseBook(body.get("book"));
        List<RuleQaDtos.Chunk> chunks = parseChunks(body.get("chunks"));
        return new RuleQaDtos.RuleQaRequest(PROTOCOL_VERSION, requestId, question, book, chunks);
    }

    private static RuleQaDtos.Book parseBook(Object rawBook) {
        if (rawBook == null) {
            throw BizException.badRequest("book 必填且必须为对象");
        }
        Map<String, Object> book = asObjectMap(rawBook, "book");
        String ruleBookId = requireText(book.get("ruleBookId"), "book.ruleBookId", 32);
        String bookName = requireText(book.get("bookName"), "book.bookName", 200);
        String edition = optionalText(book.get("edition"), "book.edition", 64);
        return new RuleQaDtos.Book(ruleBookId, bookName, edition);
    }

    private static List<RuleQaDtos.Chunk> parseChunks(Object rawChunks) {
        if (rawChunks == null) {
            throw BizException.badRequest("chunks 必填且必须为数组");
        }
        if (!(rawChunks instanceof List<?> list)) {
            throw BizException.badRequest("chunks 必须为数组");
        }
        if (list.isEmpty() || list.size() > 12) {
            throw BizException.badRequest("chunks 条数必须为 1..12");
        }
        List<RuleQaDtos.Chunk> result = new ArrayList<>();
        Set<String> chunkIds = new HashSet<>();
        long totalTextChars = 0L;
        for (int i = 0; i < list.size(); i++) {
            String prefix = "chunks[" + i + "]";
            Map<String, Object> chunk = asObjectMap(list.get(i), prefix);
            String chunkId = requireText(chunk.get("chunkId"), prefix + ".chunkId", 80);
            if (!chunkIds.add(chunkId)) {
                throw BizException.badRequest(prefix + ".chunkId 在同一请求内不得重复");
            }
            String ruleChapterId = requireText(chunk.get("ruleChapterId"), prefix + ".ruleChapterId", 32);
            String chapterNo = requireText(chunk.get("chapterNo"), prefix + ".chapterNo", 32);
            String chapterTitle = requireText(chunk.get("chapterTitle"), prefix + ".chapterTitle", 200);
            String volumeNo = requireText(chunk.get("volumeNo"), prefix + ".volumeNo", 32);
            String volumeTitle = requireText(chunk.get("volumeTitle"), prefix + ".volumeTitle", 200);
            Object rawText = chunk.get("text");
            if (!(rawText instanceof String textValue)) {
                throw BizException.badRequest(prefix + ".text 必填且必须为字符串");
            }
            String text = textValue.strip();
            if (text.isEmpty()) {
                throw BizException.badRequest(prefix + ".text 去空白后不能为空");
            }
            int textChars = codePoints(text);
            if (textChars > 2000) {
                throw BizException.badRequest(prefix + ".text 单条最长 2000 字符");
            }
            totalTextChars += textChars;
            if (totalTextChars > 12000) {
                throw BizException.badRequest("chunks[].text 字符总数不得超过 12000");
            }
            result.add(new RuleQaDtos.Chunk(chunkId, ruleChapterId, chapterNo, chapterTitle,
                    volumeNo, volumeTitle, text));
        }
        return result;
    }

    private static Map<String, Object> asObjectMap(Object raw, String field) {
        if (!(raw instanceof Map<?, ?> map)) {
            throw BizException.badRequest(field + " 必须为 JSON 对象");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String key)) {
                throw BizException.badRequest(field + " 必须为 JSON 对象");
            }
            result.put(key, entry.getValue());
        }
        return result;
    }

    private static String requireText(Object raw, String field, int maxChars) {
        if (!(raw instanceof String value)) {
            throw BizException.badRequest(field + " 必填且必须为字符串");
        }
        String stripped = value.strip();
        if (stripped.isEmpty()) {
            throw BizException.badRequest(field + " 去空白后不能为空");
        }
        if (codePoints(stripped) > maxChars) {
            throw BizException.badRequest(field + " 最长 " + maxChars + " 字符");
        }
        return stripped;
    }

    private static String optionalText(Object raw, String field, int maxChars) {
        if (raw == null) {
            return "";
        }
        if (!(raw instanceof String value)) {
            throw BizException.badRequest(field + " 必须为字符串");
        }
        String stripped = value.strip();
        if (codePoints(stripped) > maxChars) {
            throw BizException.badRequest(field + " 最长 " + maxChars + " 字符");
        }
        return stripped;
    }

    private static int codePoints(String value) {
        return value.codePointCount(0, value.length());
    }

    // ============================================================ 调用日志

    private void saveLog(String userId, ModelProviderEntity provider, RuleQaDtos.RuleQaRequest request,
                         boolean success, long latencyMs, Integer httpStatus, String errorMessage,
                         Integer promptTokens, Integer completionTokens, Integer totalTokens) {
        AiCallLogEntity log = new AiCallLogEntity();
        log.setLogId(Ids.newId());
        log.setUserId(userId);
        if (provider != null) {
            log.setProviderId(limit(provider.getProviderId(), 32));
            log.setProviderName(limit(provider.getName(), 64));
            log.setModelName(limit(provider.getModelName(), 128));
        }
        log.setScene(SCENE_RULE_QA);
        // 只记元数据与结果：不记录问题原文、切片正文、完整提示词、模型原文、回答、密钥或令牌。
        log.setRequestId(limit(request.requestId(), 64));
        log.setSuccess(success);
        log.setLatencyMs((int) Math.min(Integer.MAX_VALUE, Math.max(0L, latencyMs)));
        log.setHttpStatus(httpStatus);
        log.setPromptTokens(promptTokens);
        log.setCompletionTokens(completionTokens);
        log.setTotalTokens(totalTokens);
        log.setReplyPreview(null);
        log.setErrorMessage(limit(errorMessage, 1000));
        log.setCreatedAt(LocalDateTime.now());
        callLogRepository.save(log);
    }

    private static long elapsedMs(long startedNanos) {
        return Math.max(0L, (System.nanoTime() - startedNanos) / 1_000_000L);
    }

    private static String limit(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
