package com.yichen.drama.common.ratelimit;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 限流拦截器装配；注册到哪些路径在 WebMvcConfig 里统一决定。 */
@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitConfig {

    @Bean
    public RateLimitInterceptor rateLimitInterceptor(RateLimiter limiter, RateLimitProperties props) {
        return new RateLimitInterceptor(limiter, props);
    }
}