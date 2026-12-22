package com.flyfish.aicenter.auth;

import com.flyfish.aicenter.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 用户管理（仅超级管理员）。 */
@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class AdminUserController {

    private final AdminUserService userService;

    public AdminUserController(AdminUserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public ApiResponse<List<AdminUserDtos.UserView>> list() {
        return ApiResponse.ok(userService.list());
    }

    @PostMapping
    public ApiResponse<AdminUserDtos.UserView> create(@Valid @RequestBody AdminUserDtos.CreateUserRequest request) {
        return ApiResponse.ok(userService.create(request));
    }

    @PutMapping("/{userId}/quota")
    public ApiResponse<AdminUserDtos.UserView> updateQuota(@PathVariable String userId,
                                                           @RequestBody AdminUserDtos.QuotaRequest request) {
        return ApiResponse.ok(userService.updateQuota(userId, request));
    }
}
