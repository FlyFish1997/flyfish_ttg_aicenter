package com.flyfish.aicenter.calllog;

import com.flyfish.aicenter.common.ApiResponse;
import com.flyfish.aicenter.common.PageResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 调用日志查询。只读，写入只由模型调用方完成。
 */
@RestController
@RequestMapping("/api/call-logs")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class CallLogController {

    private final CallLogService callLogService;

    public CallLogController(CallLogService callLogService) {
        this.callLogService = callLogService;
    }

    @GetMapping
    public ApiResponse<PageResult<CallLogDtos.CallLogView>> list(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) Boolean success,
            @RequestParam(required = false) String scene,
            @RequestParam(required = false) String userId) {
        return ApiResponse.ok(callLogService.list(page, size, success, scene, userId));
    }
}
