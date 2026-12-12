package com.yichen.drama.common.ratelimit;

import com.yichen.drama.common.auth.UserContext;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 接口级限流：每个规范化路径独立计数，登录用户按 uid、匿名按 IP。
 * 排在登录拦截器之前——未登录的请求同样要限流。
 */
public class RateLimitInterceptor implements HandlerInterceptor {

    private final RateLimiter limiter;
    private final RateLimitProperties props;

    public RateLimitInterceptor(RateLimiter limiter, RateLimitProperties props) {
        this.limiter = limiter;
        this.props = props;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!props.isEnabled()) {
            return true;
        }
        if (!(handler instanceof HandlerMethod method)) {
            // 静态资源、错误页不放这里管
            return true;
        }

        RateLimit annotation = method.getMethodAnnotation(RateLimit.class);
        if (annotation == null) {
            annotation = method.getBeanType().getAnnotation(RateLimit.class);
        }

        String path = request.getRequestURI();
        RateLimitRules.Bucket bucket = RateLimitRules.bucketOf(request.getMethod(), path);
        String bucketName;
        int permits;
        int windowSeconds;
        if (annotation != null) {
            bucketName = annotation.name().isBlank() ? bucket.name().toLowerCase() : annotation.name();
            permits = Math.max(1, annotation.permits());
            windowSeconds = Math.max(1, annotation.windowSeconds());
        } else {
            bucketName = bucket.name().toLowerCase();
            permits = Math.max(1, props.permitOf(bucket));
            windowSeconds = 60;
        }

        String identity = RateLimitRules.identity(
                UserContext.uid(), RateLimitRules.clientIp(request, props.isTrustProxy()));
        RateLimiter.Decision decision =
                limiter.tryAcquire(identity, bucketName, path, permits, windowSeconds);
        if (decision.allowed()) {
            return true;
        }
        throw new BizException(ErrorCode.RATE_LIMITED,
                "请求太频繁，请 " + decision.retryAfterSeconds() + " 秒后再试");
    }
}