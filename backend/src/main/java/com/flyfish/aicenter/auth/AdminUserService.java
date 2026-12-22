package com.flyfish.aicenter.auth;

import com.flyfish.aicenter.common.BizException;
import com.flyfish.aicenter.common.Times;
import com.flyfish.aicenter.usage.UsageService;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 超级管理员维护 aicenter 用户。新用户对应该 PRD 管理员：登录名=用户ID，初始密码=用户ID。
 */
@Service
public class AdminUserService {

    private final AdminUserRepository userRepository;
    private final AuthService authService;
    private final PasswordEncoder passwordEncoder;
    private final UsageService usageService;

    public AdminUserService(AdminUserRepository userRepository, AuthService authService, PasswordEncoder passwordEncoder,
                            UsageService usageService) {
        this.userRepository = userRepository;
        this.authService = authService;
        this.passwordEncoder = passwordEncoder;
        this.usageService = usageService;
    }

    @Transactional(readOnly = true)
    public List<AdminUserDtos.UserView> list() {
        authService.requireSuperAdmin();
        var stats = usageService.statsByUser();
        return userRepository.findAll(Sort.by(Sort.Direction.ASC, "createdAt")).stream()
                .map(u -> toView(u, stats.getOrDefault(u.getUserId(), UsageService.UsageStats.ZERO))).toList();
    }

    @Transactional
    public AdminUserDtos.UserView create(AdminUserDtos.CreateUserRequest request) {
        authService.requireSuperAdmin();
        String userId = request.userId().trim();
        if (userRepository.existsById(userId) || userRepository.findByUsername(userId).isPresent()) {
            throw BizException.conflict("用户ID已存在：" + userId);
        }
        LocalDateTime now = LocalDateTime.now();
        AdminUserEntity user = new AdminUserEntity();
        user.setUserId(userId);
        user.setUsername(userId);
        // 初始密码默认为用户 ID；用户登录后可自行修改
        user.setPasswordHash(passwordEncoder.encode(userId));
        String displayName = request.displayName() == null || request.displayName().isBlank() ? userId : request.displayName().trim();
        user.setDisplayName(displayName);
        user.setRole(Roles.USER);
        user.setEnabled(true);
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        userRepository.save(user);
        return toView(user, UsageService.UsageStats.ZERO);
    }

    @Transactional
    public AdminUserDtos.UserView updateQuota(String userId, AdminUserDtos.QuotaRequest request) {
        authService.requireSuperAdmin();
        AdminUserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> BizException.notFound("用户不存在：" + userId));
        validateLimit(request.callLimit(), "调用次数上限");
        validateLimit(request.tokenLimit(), "Token 用量上限");
        user.setCallLimit(request.callLimit());
        user.setTokenLimit(request.tokenLimit());
        user.setUpdatedAt(LocalDateTime.now());
        AdminUserEntity saved = userRepository.save(user);
        return toView(saved, usageService.statsOf(userId));
    }

    private static void validateLimit(Integer value, String label) {
        if (value != null && (value < 0 || value > 2_000_000_000)) {
            throw BizException.badRequest(label + "必须为 0 到 2000000000 的整数，或留空表示不限");
        }
    }

    private static AdminUserDtos.UserView toView(AdminUserEntity u, UsageService.UsageStats stats) {
        return new AdminUserDtos.UserView(u.getUserId(), u.getUsername(),
                u.getDisplayName() == null ? u.getUsername() : u.getDisplayName(),
                u.getRole() == null ? Roles.USER : u.getRole(), u.isEnabled(), Times.format(u.getCreatedAt()),
                stats.callCount(), stats.promptTokens(), stats.completionTokens(), stats.totalTokens(),
                u.getCallLimit(), u.getTokenLimit());
    }
}
