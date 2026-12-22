package com.flyfish.aicenter.decision;

import com.flyfish.aicenter.calllog.AiCallLogEntity;
import com.flyfish.aicenter.calllog.AiCallLogRepository;
import com.flyfish.aicenter.auth.AdminUserEntity;
import com.flyfish.aicenter.auth.AuthService;
import com.flyfish.aicenter.common.BizException;
import com.flyfish.aicenter.common.ErrorCode;
import com.flyfish.aicenter.common.Ids;
import com.flyfish.aicenter.config.DecisionProperties;
import com.flyfish.aicenter.persona.PersonaEntity;
import com.flyfish.aicenter.persona.PersonaRepository;
import com.flyfish.aicenter.provider.ModelProviderEntity;
import com.flyfish.aicenter.provider.OpenAiCompatibleClient;
import com.flyfish.aicenter.provider.ProviderService;
import com.flyfish.aicenter.provider.ToolChatOutcome;
import com.flyfish.aicenter.worldview.WorldviewEntity;
import com.flyfish.aicenter.worldview.WorldviewRepository;
import com.flyfish.aicenter.usage.UsageService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 决策接口 /v2/decisions 的编排：校验请求 → 读取人格与世界观 → 渲染提示词 → 调用默认决策模型 → 返回工具调用。
 * 合法性（工具是否在本次清单、参数是否符合规则）由 PRD 判定；aicenter 只检查模型确实返回了可解析的工具调用。
 */
@Service
public class DecisionService {

    public static final String PROTOCOL_VERSION = "2.0";
    public static final String SCENE_DECISION = "DECISION";

    private final PersonaRepository personaRepository;
    private final WorldviewRepository worldviewRepository;
    private final ProviderService providerService;
    private final OpenAiCompatibleClient client;
    private final DecisionPromptRenderer renderer;
    private final AiCallLogRepository callLogRepository;
    private final DecisionProperties decisionProperties;
    private final AuthService authService;
    private final UsageService usageService;

    public DecisionService(PersonaRepository personaRepository, WorldviewRepository worldviewRepository,
                           ProviderService providerService, OpenAiCompatibleClient client,
                           DecisionPromptRenderer renderer, AiCallLogRepository callLogRepository,
                           DecisionProperties decisionProperties, AuthService authService, UsageService usageService) {
        this.personaRepository = personaRepository;
        this.worldviewRepository = worldviewRepository;
        this.providerService = providerService;
        this.client = client;
        this.renderer = renderer;
        this.callLogRepository = callLogRepository;
        this.decisionProperties = decisionProperties;
        this.authService = authService;
        this.usageService = usageService;
    }

    public DecisionDtos.DecisionResult decide(DecisionDtos.DecisionRequest request) {
        if (!PROTOCOL_VERSION.equals(request.protocolVersion())) {
            throw BizException.badRequest("不支持的协议版本：" + request.protocolVersion());
        }
        List<String> toolNames = validateTools(request.tools());
        AdminUserEntity currentUser = authService.currentUser();
        usageService.ensureWithinQuota(currentUser);
        String userId = currentUser.getUserId();

        String personaId = request.npc().personaId().trim();
        PersonaEntity persona = personaRepository.findById(personaId)
                .filter(PersonaEntity::isEnabled)
                .orElseThrow(() -> BizException.notFound("人格不存在或已停用：" + personaId));
        WorldviewEntity worldview = worldviewRepository.findById(persona.getWorldviewId())
                .orElseThrow(() -> BizException.notFound("人格所属世界观不存在：" + persona.getWorldviewId()));
        String prompt = renderer.render(request, persona, worldview, toolNames);

        ProviderService.DecisionTarget target;
        try {
            target = providerService.resolveDecisionTarget();
        } catch (BizException e) {
            saveLog(userId, null, request, false, null, null, null, e.getMessage(), null, null, null);
            throw e;
        }
        ModelProviderEntity provider = target.provider();
        if (target.keyError() != null) {
            saveLog(userId, provider, request, false, null, null, null, target.keyError(), null, null, null);
            throw new BizException(ErrorCode.MODEL_FAILED, target.keyError(), HttpStatus.BAD_GATEWAY);
        }

        ToolChatOutcome outcome;
        try {
            outcome = client.chatWithTools(provider, target.apiKeyPlain(), prompt, request.tools(),
                    decisionProperties.getTimeoutMs());
        } catch (RuntimeException e) {
            String error = "模型调用异常：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            saveLog(userId, provider, request, false, null, null, null, error, null, null, null);
            throw new BizException(ErrorCode.MODEL_FAILED, error, HttpStatus.BAD_GATEWAY);
        }

        if (outcome.timedOut()) {
            String error = outcome.error() == null ? "调用模型超时" : outcome.error();
            saveLog(userId, provider, request, false, outcome.latencyMs(), null, null, error,
                    outcome.promptTokens(), outcome.completionTokens(), outcome.totalTokens());
            throw new BizException(ErrorCode.MODEL_TIMEOUT, error, HttpStatus.GATEWAY_TIMEOUT);
        }
        if (!outcome.success()) {
            String error = outcome.error() == null ? "模型调用失败" : outcome.error();
            saveLog(userId, provider, request, false, outcome.latencyMs(), outcome.httpStatus(), null, error,
                    outcome.promptTokens(), outcome.completionTokens(), outcome.totalTokens());
            throw new BizException(ErrorCode.MODEL_FAILED, error, HttpStatus.BAD_GATEWAY);
        }

        saveLog(userId, provider, request, true, outcome.latencyMs(), outcome.httpStatus(), outcome.toolName(), null,
                outcome.promptTokens(), outcome.completionTokens(), outcome.totalTokens());
        return new DecisionDtos.DecisionResult(PROTOCOL_VERSION, request.requestId(),
                outcome.toolName(), outcome.arguments());
    }

    /** tools 必须是非空数组；每项是 {type:"function", function:{name:非空字符串,...}}。不限制工具名必须在八类内。 */
    private static List<String> validateTools(List<Map<String, Object>> tools) {
        if (tools == null || tools.isEmpty()) {
            throw BizException.badRequest("tools 不能为空");
        }
        List<String> names = new ArrayList<>();
        for (int i = 0; i < tools.size(); i++) {
            Map<String, Object> tool = tools.get(i);
            if (tool == null) {
                throw BizException.badRequest("tools[" + i + "] 必须是对象");
            }
            if (!"function".equals(tool.get("type"))) {
                throw BizException.badRequest("tools[" + i + "].type 只支持 function");
            }
            if (!(tool.get("function") instanceof Map<?, ?> function)) {
                throw BizException.badRequest("tools[" + i + "].function 必须是对象");
            }
            if (!(function.get("name") instanceof String name) || name.isBlank()) {
                throw BizException.badRequest("tools[" + i + "].function.name 必须是非空字符串");
            }
            names.add(name);
        }
        return names;
    }

    private void saveLog(String userId, ModelProviderEntity provider, DecisionDtos.DecisionRequest request, boolean success,
                         Long latencyMs, Integer httpStatus, String toolName, String errorMessage,
                         Integer promptTokens, Integer completionTokens, Integer totalTokens) {
        AiCallLogEntity log = new AiCallLogEntity();
        log.setLogId(Ids.newId());
        log.setUserId(userId);
        if (provider != null) {
            log.setProviderId(limit(provider.getProviderId(), 32));
            log.setProviderName(limit(provider.getName(), 64));
            log.setModelName(limit(provider.getModelName(), 128));
        }
        log.setScene(SCENE_DECISION);
        // 只记元数据与结果，不记录完整提示词、模型原文、工具参数或密钥。
        log.setRequestId(limit(request.requestId(), 64));
        log.setCampaignId(limit(request.campaignId(), 64));
        log.setPersonaId(limit(request.npc().personaId().trim(), 32));
        log.setToolName(limit(toolName, 64));
        log.setSuccess(success);
        log.setLatencyMs(latencyMs == null ? null
                : (int) Math.min(Integer.MAX_VALUE, Math.max(0L, latencyMs)));
        log.setHttpStatus(httpStatus);
        log.setPromptTokens(promptTokens);
        log.setCompletionTokens(completionTokens);
        log.setTotalTokens(totalTokens);
        log.setReplyPreview(null);
        log.setErrorMessage(limit(errorMessage, 1000));
        log.setCreatedAt(LocalDateTime.now());
        callLogRepository.save(log);
    }

    private static String limit(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
