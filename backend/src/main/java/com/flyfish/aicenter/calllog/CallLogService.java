package com.flyfish.aicenter.calllog;

import com.flyfish.aicenter.common.PageResult;
import com.flyfish.aicenter.common.Times;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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
    public PageResult<CallLogDtos.CallLogView> list(Integer page, Integer size, Boolean success, String scene) {
        int p = PageResult.normalizedPage(page);
        int s = PageResult.normalizedSize(size);
        Pageable pageable = PageRequest.of(p - 1, s, Sort.by(Sort.Direction.DESC, "createdAt"));
        String normalizedScene = scene == null || scene.isBlank() ? null : scene.trim();
        Page<AiCallLogEntity> result;
        if (normalizedScene != null) {
            result = success == null
                    ? repository.findByScene(normalizedScene, pageable)
                    : repository.findBySceneAndSuccess(normalizedScene, success ? 1 : 0, pageable);
        } else {
            result = success == null
                    ? repository.findAll(pageable)
                    : repository.findBySuccess(success ? 1 : 0, pageable);
        }
        List<CallLogDtos.CallLogView> items = result.getContent().stream().map(CallLogService::toView).toList();
        return new PageResult<>(items, result.getTotalElements(), p, s);
    }

    public static CallLogDtos.CallLogView toView(AiCallLogEntity e) {
        return new CallLogDtos.CallLogView(e.getLogId(), e.getProviderId(), e.getProviderName(), e.getScene(),
                e.getModelName(), e.getRequestId(), e.getCampaignId(), e.getPersonaId(), e.getToolName(),
                e.isSuccess(), e.getLatencyMs(), e.getHttpStatus(), e.getReplyPreview(),
                e.getErrorMessage(), Times.format(e.getCreatedAt()));
    }
}
