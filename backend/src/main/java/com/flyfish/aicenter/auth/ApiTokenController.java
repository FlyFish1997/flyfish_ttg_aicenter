package com.flyfish.aicenter.auth;

import com.flyfish.aicenter.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 当前登录用户管理自己的 API 鉴权令牌（可多条）。 */
@RestController
@RequestMapping("/api/auth/tokens")
public class ApiTokenController {

    private final ApiTokenService tokenService;
    private final AuthService authService;

    public ApiTokenController(ApiTokenService tokenService, AuthService authService) {
        this.tokenService = tokenService;
        this.authService = authService;
    }

    @GetMapping
    public ApiResponse<List<ApiTokenDtos.TokenView>> list() {
        return ApiResponse.ok(tokenService.list(authService.currentUser().getUserId()));
    }

    @PostMapping
    public ApiResponse<ApiTokenDtos.TokenCreatedView> create(@Valid @RequestBody ApiTokenDtos.CreateTokenRequest request) {
        return ApiResponse.ok(tokenService.create(authService.currentUser().getUserId(), request.name()));
    }

    @DeleteMapping("/{tokenId}")
    public ApiResponse<Void> revoke(@PathVariable String tokenId) {
        tokenService.revoke(authService.currentUser().getUserId(), tokenId);
        return ApiResponse.ok();
    }
}
