package com.yichen.drama.common.auth;

import com.yichen.drama.auth.domain.JwtProvider;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 只负责「有 token 就解析、把 uid 放进上下文」，是否强制登录交给 LoginInterceptor。
 * 解析失败不在这里抛异常——公开接口带着过期 token 也该能正常访问。
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final String PREFIX = "Bearer ";

    private final JwtProvider jwtProvider;

    public JwtAuthFilter(JwtProvider jwtProvider) {
        this.jwtProvider = jwtProvider;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith(PREFIX)) {
            try {
                var claims = jwtProvider.parseAccess(header.substring(PREFIX.length()).trim());
                UserContext.set(jwtProvider.uidOf(claims));
            } catch (RuntimeException ignored) {
                // 无效 token 按匿名处理，拦截器会决定是否需要登录
            }
        }
        try {
            chain.doFilter(request, response);
        } finally {
            UserContext.clear();
        }
    }
}
