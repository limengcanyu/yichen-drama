package com.yichen.drama.common.web;

import com.yichen.drama.common.auth.AdminInterceptor;
import com.yichen.drama.common.auth.LoginInterceptor;
import com.yichen.drama.common.ratelimit.RateLimitInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final AdminInterceptor adminInterceptor;
    private final RateLimitInterceptor rateLimitInterceptor;

    public WebMvcConfig(AdminInterceptor adminInterceptor, RateLimitInterceptor rateLimitInterceptor) {
        this.adminInterceptor = adminInterceptor;
        this.rateLimitInterceptor = rateLimitInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 限流先于身份校验：未登录的请求同样要计数
        registry.addInterceptor(rateLimitInterceptor).addPathPatterns("/api/**");
        registry.addInterceptor(new LoginInterceptor()).addPathPatterns("/api/**");
        // 后台身份与观众身份物理隔离：/api/v1/admin/** 只认后台令牌
        registry.addInterceptor(adminInterceptor)
                .addPathPatterns("/api/v1/admin/**")
                .excludePathPatterns("/api/v1/admin/auth/login");
    }
}