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
    public PageResult<CallLogDtos.CallLogView> list(Integer page, Integer size, Boolean success) {
        int p = PageResult.normalizedPage(page);
        int s = PageResult.normalizedSize(size);
        Pageable pageable = PageRequest.of(p - 1, s, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<AiCallLogEntity> result = success == null
                ? repository.findAll(pageable)
                : repository.findBySuccess(success ? 1 : 0, pageable);
        List<CallLogDtos.CallLogView> items = result.getContent().stream().map(CallLogService::toView).toList();
        return new PageResult<>(items, result.getTotalElements(), p, s);
    }

    public static CallLogDtos.CallLogView toView(AiCallLogEntity e) {
        return new CallLogDtos.CallLogView(e.getLogId(), e.getProviderId(), e.getProviderName(), e.getScene(),
                e.getModelName(), e.isSuccess(), e.getLatencyMs(), e.getHttpStatus(), e.getReplyPreview(),
                e.getErrorMessage(), Times.format(e.getCreatedAt()));
    }
}
