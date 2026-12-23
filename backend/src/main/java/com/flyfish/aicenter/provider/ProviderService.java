package com.flyfish.aicenter.provider;

import com.flyfish.aicenter.calllog.AiCallLogEntity;
import com.flyfish.aicenter.calllog.AiCallLogRepository;
import com.flyfish.aicenter.auth.AdminUserEntity;
import com.flyfish.aicenter.auth.AuthService;
import com.flyfish.aicenter.common.BizException;
import com.flyfish.aicenter.common.ErrorCode;
import com.flyfish.aicenter.common.Ids;
import com.flyfish.aicenter.common.PageResult;
import com.flyfish.aicenter.common.SecretCipher;
import com.flyfish.aicenter.common.Times;
import com.flyfish.aicenter.usage.UsageService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 模型服务的管理与连通性测试。
 */
@Service
public class ProviderService {

    public static final String TYPE_OPENAI_COMPATIBLE = "OPENAI_COMPATIBLE";
    public static final String SCENE_CONNECTIVITY_TEST = "CONNECTIVITY_TEST";
    private static final String TEST_PROMPT = "请只回复：连接成功";
    private static final int DEFAULT_TIMEOUT_MS = 15000;

    private final ModelProviderRepository repository;
    private final AiCallLogRepository callLogRepository;
    private final SecretCipher secretCipher;
    private final OpenAiCompatibleClient client;
    private final AuthService authService;
    private final UsageService usageService;

    public ProviderService(ModelProviderRepository repository, AiCallLogRepository callLogRepository,
                           SecretCipher secretCipher, OpenAiCompatibleClient client,
                           AuthService authService, UsageService usageService) {
        this.repository = repository;
        this.callLogRepository = callLogRepository;
        this.secretCipher = secretCipher;
        this.client = client;
        this.authService = authService;
        this.usageService = usageService;
    }

    @Transactional(readOnly = true)
    public PageResult<ProviderDtos.ProviderView> list(String keyword, Integer page, Integer size) {
        int p = PageResult.normalizedPage(page);
        int s = PageResult.normalizedSize(size);
        Pageable pageable = PageRequest.of(p - 1, s, Sort.by(Sort.Direction.DESC, "updatedAt"));
        String kw = keyword == null ? "" : keyword.trim();
        Page<ModelProviderEntity> result = kw.isEmpty()
                ? repository.findAll(pageable)
                : repository.findByNameContainingIgnoreCaseOrBaseUrlContainingIgnoreCaseOrModelNameContainingIgnoreCase(
                        kw, kw, kw, pageable);
        List<ProviderDtos.ProviderView> items = result.getContent().stream().map(this::toView).toList();
        return new PageResult<>(items, result.getTotalElements(), p, s);
    }

    @Transactional(readOnly = true)
    public ProviderDtos.ProviderView get(String providerId) {
        return toView(require(providerId));
    }

    @Transactional
    public ProviderDtos.ProviderView create(ProviderDtos.ProviderRequest request) {
        String name = request.name().trim();
        if (repository.findByNameIgnoreCase(name).isPresent()) {
            throw BizException.conflict("模型服务名称已存在：" + name);
        }
        boolean enabled = request.enabled() == null || request.enabled();
        boolean decisionDefault = Boolean.TRUE.equals(request.decisionDefault());
        boolean ruleQaDefault = Boolean.TRUE.equals(request.ruleQaDefault());
        if (decisionDefault && !enabled) {
            throw BizException.badRequest("停用的模型服务不能设为决策默认模型");
        }
        if (ruleQaDefault && !enabled) {
            throw BizException.badRequest("停用的模型服务不能设为规则问答默认模型");
        }
        LocalDateTime now = LocalDateTime.now();
        ModelProviderEntity entity = new ModelProviderEntity();
        entity.setProviderId(Ids.newId());
        applyCommon(entity, request);
        entity.setTimeoutMs(request.timeoutMs() == null ? DEFAULT_TIMEOUT_MS : request.timeoutMs());
        entity.setEnabled(enabled);
        entity.setDecisionDefault(decisionDefault);
        entity.setRuleQaDefault(ruleQaDefault);
        String apiKey = clean(request.apiKey());
        entity.setApiKeyCipher(apiKey == null ? null : secretCipher.encrypt(apiKey));
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        if (decisionDefault) {
            repository.clearOtherDecisionDefaults(entity.getProviderId(), now);
        }
        if (ruleQaDefault) {
            repository.clearOtherRuleQaDefaults(entity.getProviderId(), now);
        }
        return toView(repository.save(entity));
    }

    @Transactional
    public ProviderDtos.ProviderView update(String providerId, ProviderDtos.ProviderRequest request) {
        ModelProviderEntity entity = require(providerId);
        String name = request.name().trim();
        repository.findByNameIgnoreCase(name).ifPresent(other -> {
            if (!other.getProviderId().equals(providerId)) {
                throw BizException.conflict("模型服务名称已存在：" + name);
            }
        });
        applyCommon(entity, request);
        boolean effectiveEnabled = request.enabled() != null ? request.enabled() : entity.isEnabled();
        boolean effectiveDefault = request.decisionDefault() != null
                ? request.decisionDefault()
                : entity.isDecisionDefault();
        if (effectiveDefault && !effectiveEnabled) {
            if (Boolean.TRUE.equals(request.decisionDefault())) {
                throw BizException.badRequest("停用的模型服务不能设为决策默认模型");
            }
            // 停用原先的决策默认模型：自动清除标记，直到管理员重新指定。
            effectiveDefault = false;
        }
        boolean effectiveRuleQaDefault = request.ruleQaDefault() != null
                ? request.ruleQaDefault()
                : entity.isRuleQaDefault();
        if (effectiveRuleQaDefault && !effectiveEnabled) {
            if (Boolean.TRUE.equals(request.ruleQaDefault())) {
                throw BizException.badRequest("停用的模型服务不能设为规则问答默认模型");
            }
            // 停用原先的规则问答默认模型：自动清除标记，直到管理员重新指定。
            effectiveRuleQaDefault = false;
        }
        if (request.timeoutMs() != null) {
            entity.setTimeoutMs(request.timeoutMs());
        }
        if (request.enabled() != null) {
            entity.setEnabled(request.enabled());
        }
        String apiKey = clean(request.apiKey());
        if (apiKey != null) {
            entity.setApiKeyCipher(secretCipher.encrypt(apiKey));
        }
        LocalDateTime now = LocalDateTime.now();
        if (effectiveDefault) {
            repository.clearOtherDecisionDefaults(providerId, now);
        }
        if (effectiveRuleQaDefault) {
            repository.clearOtherRuleQaDefaults(providerId, now);
        }
        entity.setDecisionDefault(effectiveDefault);
        entity.setRuleQaDefault(effectiveRuleQaDefault);
        entity.setUpdatedAt(now);
        return toView(repository.save(entity));
    }

    @Transactional
    public void delete(String providerId) {
        repository.delete(require(providerId));
    }

    /**
     * 读取决策默认模型并解密密钥。无可用默认模型返回 50200（HTTP 502），由决策接口统一包装。
     * 密钥无法解密时不在此处抛异常：返回 keyError，由决策服务记录失败调用日志后再报错。
     */
    @Transactional(readOnly = true)
    public DecisionTarget resolveDecisionTarget() {
        ModelProviderEntity provider = repository.findFirstByDecisionDefaultAndEnabled(1, 1)
                .filter(e -> TYPE_OPENAI_COMPATIBLE.equals(e.getProviderType()))
                .orElseThrow(() -> new BizException(ErrorCode.MODEL_FAILED,
                        "未配置可用的决策默认模型", HttpStatus.BAD_GATEWAY));
        String apiKey = null;
        String keyError = null;
        if (provider.getApiKeyCipher() != null && !provider.getApiKeyCipher().isBlank()) {
            try {
                apiKey = secretCipher.decrypt(provider.getApiKeyCipher());
            } catch (RuntimeException e) {
                keyError = "决策默认模型的 API 密钥无法解密";
            }
        }
        return new DecisionTarget(provider, apiKey, keyError);
    }

    /**
     * 读取规则问答默认模型并解密密钥。无可用默认模型返回 503 / 50300；密钥无法解密时返回 keyError，
     * 由规则问答服务记录失败调用日志后再报 503 / 50300。绝不使用决策默认模型顶替。
     */
    @Transactional(readOnly = true)
    public RuleQaTarget resolveRuleQaTarget() {
        ModelProviderEntity provider = repository.findFirstByRuleQaDefaultAndEnabled(1, 1)
                .filter(e -> TYPE_OPENAI_COMPATIBLE.equals(e.getProviderType()))
                .orElseThrow(() -> new BizException(ErrorCode.NOT_CONFIGURED,
                        "未配置可用的规则问答默认模型", HttpStatus.SERVICE_UNAVAILABLE));
        String apiKey = null;
        String keyError = null;
        if (provider.getApiKeyCipher() != null && !provider.getApiKeyCipher().isBlank()) {
            try {
                apiKey = secretCipher.decrypt(provider.getApiKeyCipher());
            } catch (RuntimeException e) {
                keyError = "规则问答默认模型的 API 密钥无法解密";
            }
        }
        return new RuleQaTarget(provider, apiKey, keyError);
    }

    /** 决策默认模型的解析结果。apiKeyPlain 可能为空；keyError 非空表示密钥解密失败。 */
    public record DecisionTarget(ModelProviderEntity provider, String apiKeyPlain, String keyError) {
    }

    /** 规则问答默认模型的解析结果。apiKeyPlain 可能为空；keyError 非空表示密钥解密失败。 */
    public record RuleQaTarget(ModelProviderEntity provider, String apiKeyPlain, String keyError) {
    }

    /**
     * 发起最小对话请求并记录调用日志。上游失败不抛业务异常，返回 success=false。
     */
    @Transactional
    public ProviderDtos.TestResult test(String providerId) {
        ModelProviderEntity entity = require(providerId);
        AdminUserEntity currentUser = authService.currentUser();
        usageService.ensureWithinQuota(currentUser);
        String apiKey = null;
        String keyError = null;
        if (entity.getApiKeyCipher() != null && !entity.getApiKeyCipher().isBlank()) {
            try {
                apiKey = secretCipher.decrypt(entity.getApiKeyCipher());
            } catch (RuntimeException e) {
                keyError = e.getMessage();
            }
        }
        ChatResult result = keyError != null
                ? ChatResult.failure(null, 0L, keyError)
                : client.chat(entity, apiKey, TEST_PROMPT);

        LocalDateTime now = LocalDateTime.now();
        String reply = OpenAiCompatibleClient.truncate(result.reply(), 500);
        String error = OpenAiCompatibleClient.truncate(result.error(), 1000);

        AiCallLogEntity log = new AiCallLogEntity();
        log.setLogId(Ids.newId());
        log.setProviderId(entity.getProviderId());
        log.setProviderName(entity.getName());
        log.setUserId(currentUser.getUserId());
        log.setScene(SCENE_CONNECTIVITY_TEST);
        log.setModelName(entity.getModelName());
        log.setSuccess(result.success());
        log.setLatencyMs((int) Math.min(Integer.MAX_VALUE, Math.max(0L, result.latencyMs())));
        log.setHttpStatus(result.httpStatus());
        log.setPromptTokens(result.promptTokens());
        log.setCompletionTokens(result.completionTokens());
        log.setTotalTokens(result.totalTokens());
        log.setReplyPreview(reply);
        log.setErrorMessage(error);
        log.setCreatedAt(now);
        callLogRepository.save(log);

        return new ProviderDtos.TestResult(result.success(), result.latencyMs(), result.httpStatus(),
                reply, error, log.getLogId(), Times.format(now));
    }

    private void applyCommon(ModelProviderEntity entity, ProviderDtos.ProviderRequest request) {
        String type = request.providerType().trim().toUpperCase();
        if (!TYPE_OPENAI_COMPATIBLE.equals(type)) {
            throw BizException.badRequest("服务类型只支持 " + TYPE_OPENAI_COMPATIBLE);
        }
        entity.setName(request.name().trim());
        entity.setProviderType(type);
        entity.setBaseUrl(request.baseUrl().trim().replaceAll("/+$", ""));
        entity.setModelName(request.modelName().trim());
        entity.setRemark(clean(request.remark()));
    }

    private ModelProviderEntity require(String providerId) {
        return repository.findById(providerId)
                .orElseThrow(() -> BizException.notFound("模型服务不存在：" + providerId));
    }

    private ProviderDtos.ProviderView toView(ModelProviderEntity entity) {
        boolean hasKey = entity.getApiKeyCipher() != null && !entity.getApiKeyCipher().isBlank();
        // 只回显「是否已配置」。不解密给视图用，不返回任何明文或明文片段。
        return new ProviderDtos.ProviderView(entity.getProviderId(), entity.getName(), entity.getProviderType(),
                entity.getBaseUrl(), entity.getModelName(), entity.getTimeoutMs(), entity.isEnabled(),
                entity.isDecisionDefault(), entity.isRuleQaDefault(),
                entity.getRemark() == null ? "" : entity.getRemark(), hasKey,
                Times.format(entity.getCreatedAt()), Times.format(entity.getUpdatedAt()));
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
