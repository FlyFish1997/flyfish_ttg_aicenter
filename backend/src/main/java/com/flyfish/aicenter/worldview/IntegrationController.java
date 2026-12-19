package com.flyfish.aicenter.worldview;

import com.flyfish.aicenter.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 外部系统（PRD）集成入口。使用用户在管理台生成的 API 鉴权令牌（Bearer aic_...）。
 */
@RestController
@RequestMapping("/api/integration")
public class IntegrationController {

    private final WorldviewService worldviewService;

    public IntegrationController(WorldviewService worldviewService) {
        this.worldviewService = worldviewService;
    }

    @PostMapping("/worldviews/sync")
    public ApiResponse<WorldviewDtos.SyncResult> syncWorldview(@Valid @RequestBody WorldviewDtos.SyncWorldviewRequest request) {
        return ApiResponse.ok(worldviewService.sync(request));
    }
}
