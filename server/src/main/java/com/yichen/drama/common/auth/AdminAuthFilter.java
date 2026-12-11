package com.yichen.drama.common.auth;

import com.yichen.drama.admin.domain.AdminRole;
import com.yichen.drama.auth.domain.JwtProvider;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 后台令牌解析：只对 /api/v1/admin/** 生效，解析成功把后台身份放进 {@link AdminContext}。
 * 是否必须登录、账号是否停用交给 AdminInterceptor；解析失败按匿名处理。
 */
@Component
public class AdminAuthFilter extends OncePerRequestFilter {

    private static final String PREFIX = "/api/v1/admin";
    private static final String BEARER = "Bearer ";

    private final JwtProvider jwtProvider;

    public AdminAuthFilter(JwtProvider jwtProvider) {
        this.jwtProvider = jwtProvider;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith(BEARER)) {
            try {
                Claims claims = jwtProvider.parseAdmin(header.substring(BEARER.length()).trim());
                AdminContext.set(new AdminContext.Principal(
                        jwtProvider.adminIdOf(claims),
                        String.valueOf(claims.getSubject()),
                        String.valueOf(claims.get("name")),
                        AdminRole.of(String.valueOf(claims.get("role")))));
            } catch (RuntimeException ignored) {
                // 观众 token、过期 token 都按匿名处理
            }
        }
        try {
            chain.doFilter(request, response);
        } finally {
            AdminContext.clear();
        }
    }
}