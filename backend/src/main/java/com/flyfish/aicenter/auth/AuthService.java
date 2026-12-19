package com.flyfish.aicenter.auth;

import com.flyfish.aicenter.common.BizException;
import com.flyfish.aicenter.common.ErrorCode;
import com.flyfish.aicenter.common.Ids;
import com.flyfish.aicenter.common.Times;
import com.flyfish.aicenter.config.AdminProperties;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 管理端登录、令牌签发、令牌校验与注销。
 */
@Service
public class AuthService {

    private final AdminUserRepository userRepository;
    private final AdminTokenRepository tokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AdminProperties properties;

    public AuthService(AdminUserRepository userRepository, AdminTokenRepository tokenRepository,
                       PasswordEncoder passwordEncoder, AdminProperties properties) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
    }

    @Transactional
    public AuthDtos.LoginView login(String rawUsername, String rawPassword) {
        String username = rawUsername == null ? "" : rawUsername.trim();
        AdminUserEntity user = userRepository.findByUsername(username)
                .filter(AdminUserEntity::isEnabled)
                .orElse(null);
        if (user == null || rawPassword == null || !passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            throw BizException.unauthorized(ErrorCode.BAD_CREDENTIALS, "用户名或密码错误");
        }
        String rawToken = TokenHasher.newRawToken();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plusHours(properties.getTokenTtlHours());
        AdminTokenEntity token = new AdminTokenEntity();
        token.setTokenHash(TokenHasher.sha256Hex(rawToken));
        token.setUserId(user.getUserId());
        token.setCreatedAt(now);
        token.setExpiresAt(expiresAt);
        tokenRepository.save(token);
        String role = user.getRole() == null ? Roles.USER : user.getRole();
        String displayName = user.getDisplayName() == null ? user.getUsername() : user.getDisplayName();
        return new AuthDtos.LoginView(rawToken, user.getUserId(), user.getUsername(), displayName, role, Times.format(expiresAt));
    }

    /**
     * 解析 Bearer 令牌为有效管理员。无效、过期、用户停用一律返回空。
     */
    @Transactional(readOnly = true)
    public Optional<AdminUserEntity> resolve(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        AdminTokenEntity token = tokenRepository.findById(TokenHasher.sha256Hex(rawToken)).orElse(null);
        if (token == null || !token.getExpiresAt().isAfter(LocalDateTime.now())) {
            return Optional.empty();
        }
        return userRepository.findById(token.getUserId()).filter(AdminUserEntity::isEnabled);
    }

    @Transactional
    public void logout(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        String hash = TokenHasher.sha256Hex(rawToken);
        tokenRepository.findById(hash).ifPresent(tokenRepository::delete);
    }

    public String currentUsername() {
        return currentUser().getUsername();
    }

    @Transactional(readOnly = true)
    public AdminUserEntity currentUser() {
        var authentication = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof org.springframework.security.authentication.AnonymousAuthenticationToken) {
            throw BizException.unauthorized(ErrorCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        return userRepository.findByUsername(authentication.getName()).filter(AdminUserEntity::isEnabled)
                .orElseThrow(() -> BizException.unauthorized(ErrorCode.UNAUTHORIZED, "未登录或登录已过期"));
    }

    public boolean isSuperAdmin(AdminUserEntity user) {
        return Roles.SUPER_ADMIN.equals(user.getRole());
    }

    public void requireSuperAdmin() {
        if (!isSuperAdmin(currentUser())) {
            throw BizException.forbidden("仅超级管理员可以执行该操作");
        }
    }

    @Transactional
    public void changePassword(String oldPassword, String newPassword) {
        AdminUserEntity user = currentUser();
        if (!passwordEncoder.matches(oldPassword, user.getPasswordHash())) {
            throw BizException.badRequest("原密码不正确");
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw BizException.badRequest("新密码不得与原密码相同");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setUpdatedAt(LocalDateTime.now());
        userRepository.save(user);
        // 改密后让所有登录会话失效；已签发的 API 鉴权令牌不受影响
        tokenRepository.deleteByUserId(user.getUserId());
    }
}
