package com.flyfish.aicenter.provider;

import com.flyfish.aicenter.common.ApiResponse;
import com.flyfish.aicenter.common.PageResult;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 模型服务管理。全部接口都要求管理员令牌（由 SecurityConfig 统一拦截）。
 */
@RestController
@RequestMapping("/api/providers")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class ProviderController {

    private final ProviderService providerService;

    public ProviderController(ProviderService providerService) {
        this.providerService = providerService;
    }

    @GetMapping
    public ApiResponse<PageResult<ProviderDtos.ProviderView>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(providerService.list(keyword, page, size));
    }

    @GetMapping("/{providerId}")
    public ApiResponse<ProviderDtos.ProviderView> get(@PathVariable String providerId) {
        return ApiResponse.ok(providerService.get(providerId));
    }

    @PostMapping
    public ApiResponse<ProviderDtos.ProviderView> create(@Valid @RequestBody ProviderDtos.ProviderRequest request) {
        return ApiResponse.ok(providerService.create(request));
    }

    @PutMapping("/{providerId}")
    public ApiResponse<ProviderDtos.ProviderView> update(@PathVariable String providerId,
                                                         @Valid @RequestBody ProviderDtos.ProviderRequest request) {
        return ApiResponse.ok(providerService.update(providerId, request));
    }

    @DeleteMapping("/{providerId}")
    public ApiResponse<Void> delete(@PathVariable String providerId) {
        providerService.delete(providerId);
        return ApiResponse.ok();
    }

    @PostMapping("/{providerId}/test")
    public ApiResponse<ProviderDtos.TestResult> test(@PathVariable String providerId) {
        return ApiResponse.ok(providerService.test(providerId));
    }
}
