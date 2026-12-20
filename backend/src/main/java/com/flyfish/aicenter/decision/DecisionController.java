package com.flyfish.aicenter.decision;

import com.flyfish.aicenter.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 决策接口（协议 v2.0）。要求 Bearer 鉴权：管理员登录令牌或用户 API 鉴权令牌均可。
 * 协议真源见 docs/AI中心协议.md；返回结构见 §8。
 */
@RestController
@RequestMapping("/v2/decisions")
public class DecisionController {

    private final DecisionService decisionService;

    public DecisionController(DecisionService decisionService) {
        this.decisionService = decisionService;
    }

    @PostMapping
    public ApiResponse<DecisionDtos.DecisionResult> decide(@Valid @RequestBody DecisionDtos.DecisionRequest request) {
        return ApiResponse.ok(decisionService.decide(request));
    }
}
