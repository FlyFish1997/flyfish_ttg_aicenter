package com.flyfish.aicenter.ruleqa;

import com.flyfish.aicenter.common.ApiResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 规则问答接口（协议 v1.0）。要求 Bearer 鉴权：管理员登录令牌或用户 API 鉴权令牌均可。
 * 协议真源见 docs/规则问答协议.md；请求在服务层严格校验，避免错误消息回显请求正文。
 */
@RestController
@RequestMapping("/v2/rule-qa")
public class RuleQaController {

    private final RuleQaService ruleQaService;

    public RuleQaController(RuleQaService ruleQaService) {
        this.ruleQaService = ruleQaService;
    }

    @PostMapping
    public ApiResponse<RuleQaDtos.RuleQaResult> answer(@RequestBody Object body) {
        return ApiResponse.ok(ruleQaService.answer(body));
    }
}
