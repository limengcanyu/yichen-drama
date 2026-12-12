package com.yichen.drama.common.observe;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 记录每个 /api 请求的耗时与状态码。放在最外层，连限流拦掉的 429 也要算进 5xx/错误统计里。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class MetricsFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(MetricsFilter.class);

    private final RequestStats stats;
    private final ObserveProperties props;

    public MetricsFilter(RequestStats stats, ObserveProperties props) {
        this.stats = stats;
        this.props = props;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            long elapsed = (System.nanoTime() - start) / 1_000_000L;
            try {
                stats.record(response.getStatus(), elapsed, props.getSlowMillis());
            } catch (RuntimeException e) {
                // 统计出问题绝不能影响业务请求
                log.debug("record request metrics failed: {}", e.toString());
            }
        }
    }
}