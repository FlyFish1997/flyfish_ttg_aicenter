package com.flyfish.aicenter.auth;

import com.flyfish.aicenter.common.BizException;
import com.flyfish.aicenter.common.Ids;
import com.flyfish.aicenter.common.Times;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 用户自建的 API 鉴权令牌（供 PRD 等外部系统调用）。库中只存 SHA-256 摘要；同一用户可有多条。
 */
@Service
public class ApiTokenService {

    private static final String PREFIX = "aic_";

    private final ApiTokenRepository tokenRepository;
    private final AdminUserRepository userRepository;

    public ApiTokenService(ApiTokenRepository tokenRepository, AdminUserRepository userRepository) {
        this.tokenRepository = tokenRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<ApiTokenDtos.TokenView> list(String userId) {
        return tokenRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(t -> new ApiTokenDtos.TokenView(t.getTokenId(), t.getName(),
                        Times.format(t.getCreatedAt()), Times.format(t.getLastUsedAt())))
                .toList();
    }

    @Transactional
    public ApiTokenDtos.TokenCreatedView create(String userId, String rawName) {
        String rawToken = PREFIX + TokenHasher.newRawToken();
        LocalDateTime now = LocalDateTime.now();
        ApiTokenEntity entity = new ApiTokenEntity();
        entity.setTokenId(Ids.newId());
        entity.setUserId(userId);
        entity.setName(rawName.trim());
        entity.setTokenHash(TokenHasher.sha256Hex(rawToken));
        entity.setCreatedAt(now);
        tokenRepository.save(entity);
        return new ApiTokenDtos.TokenCreatedView(entity.getTokenId(), entity.getName(), rawToken, Times.format(now));
    }

    @Transactional
    public void revoke(String userId, String tokenId) {
        ApiTokenEntity entity = tokenRepository.findById(tokenId)
                .filter(t -> t.getUserId().equals(userId))
                .orElseThrow(() -> BizException.notFound("鉴权令牌不存在：" + tokenId));
        tokenRepository.delete(entity);
    }

    /** 解析 API 鉴权令牌为有效用户，并记录最近使用时间。登录令牌不走这里。 */
    @Transactional
    public Optional<AdminUserEntity> resolveUser(String rawToken) {
        if (rawToken == null || !rawToken.startsWith(PREFIX)) {
            return Optional.empty();
        }
        ApiTokenEntity token = tokenRepository.findByTokenHash(TokenHasher.sha256Hex(rawToken)).orElse(null);
        if (token == null) {
            return Optional.empty();
        }
        Optional<AdminUserEntity> user = userRepository.findById(token.getUserId()).filter(AdminUserEntity::isEnabled);
        if (user.isPresent()) {
            token.setLastUsedAt(LocalDateTime.now());
            tokenRepository.save(token);
        }
        return user;
    }
}
