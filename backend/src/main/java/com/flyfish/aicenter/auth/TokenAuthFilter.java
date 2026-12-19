package com.flyfish.aicenter.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * 从 Authorization: Bearer 头解析令牌。无效令牌不抛异常，交给 Spring Security 的 401 入口处理。
 */
@Component
public class TokenAuthFilter extends OncePerRequestFilter {

    private static final String HEADER = "Authorization";
    private static final String PREFIX = "Bearer ";

    private final AuthService authService;
    private final ApiTokenService apiTokenService;

    public TokenAuthFilter(AuthService authService, ApiTokenService apiTokenService) {
        this.authService = authService;
        this.apiTokenService = apiTokenService;
    }

    static String extractBearer(HttpServletRequest request) {
        String header = request.getHeader(HEADER);
        if (header == null || !header.startsWith(PREFIX)) {
            return null;
        }
        String token = header.substring(PREFIX.length()).trim();
        return token.isEmpty() ? null : token;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String rawToken = extractBearer(request);
        if (rawToken != null) {
            Optional<AdminUserEntity> user = authService.resolve(rawToken);
            if (user.isEmpty()) {
                user = apiTokenService.resolveUser(rawToken);
            }
            if (user.isPresent()) {
                String role = user.get().getRole() == null ? Roles.USER : user.get().getRole();
                var authentication = new UsernamePasswordAuthenticationToken(
                        user.get().getUsername(), null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }
        chain.doFilter(request, response);
    }
}
