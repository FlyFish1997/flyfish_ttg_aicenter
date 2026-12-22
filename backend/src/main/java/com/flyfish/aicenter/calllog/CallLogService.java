package com.flyfish.aicenter.calllog;

import com.flyfish.aicenter.common.PageResult;
import com.flyfish.aicenter.common.Times;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 调用日志只读查询。
 */
@Service
public class CallLogService {

    private final AiCallLogRepository repository;

    public CallLogService(AiCallLogRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public PageResult<CallLogDtos.CallLogView> list(Integer page, Integer size, Boolean success, String scene,
                                                     String userId) {
        int p = PageResult.normalizedPage(page);
        int s = PageResult.normalizedSize(size);
        Pageable pageable = PageRequest.of(p - 1, s, Sort.by(Sort.Direction.DESC, "createdAt"));
        String normalizedScene = scene == null || scene.isBlank() ? null : scene.trim();
        String normalizedUserId = userId == null || userId.isBlank() ? null : userId.trim();
        Integer successValue = success == null ? null : (success ? 1 : 0);
        Specification<AiCallLogEntity> spec = (root, query, cb) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            if (normalizedUserId != null) {
                predicates.add(cb.equal(root.get("userId"), normalizedUserId));
            }
            if (normalizedScene != null) {
                predicates.add(cb.equal(root.get("scene"), normalizedScene));
            }
            if (successValue != null) {
                predicates.add(cb.equal(root.get("success"), successValue));
            }
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        Page<AiCallLogEntity> result = repository.findAll(spec, pageable);
        List<CallLogDtos.CallLogView> items = result.getContent().stream().map(CallLogService::toView).toList();
        return new PageResult<>(items, result.getTotalElements(), p, s);
    }

    public static CallLogDtos.CallLogView toView(AiCallLogEntity e) {
        return new CallLogDtos.CallLogView(e.getLogId(), e.getProviderId(), e.getProviderName(), e.getScene(),
                e.getModelName(), e.getUserId(), e.getPromptTokens(), e.getCompletionTokens(), e.getTotalTokens(),
                e.getRequestId(), e.getCampaignId(), e.getPersonaId(), e.getToolName(),
                e.isSuccess(), e.getLatencyMs(), e.getHttpStatus(), e.getReplyPreview(),
                e.getErrorMessage(), Times.format(e.getCreatedAt()));
    }
}
