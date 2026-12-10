package com.yichen.drama.common.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;

/**
 * 浏览器直连 API 的跨域配置。
 * 本地开发 H5 跑在 5173、后台跑在 5174，与后端 8080 不同源；播放清单与切片由播放器直接请求，
 * 走不了 Vite 的 /api 代理，必须由服务端放行（见 ADR-0002）。
 * 生产默认留空：App 与小程序不需要 CORS，Web 若跨域再按实际域名配置。
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private static final Logger log = LoggerFactory.getLogger(CorsConfig.class);

    private final String[] allowedOrigins;

    public CorsConfig(@Value("${yichen.drama.web.cors.allowed-origins:}") String origins) {
        this.allowedOrigins = Arrays.stream(origins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toArray(String[]::new);
        if (allowedOrigins.length > 0) {
            log.info("cors allowed origins: {}", String.join(", ", allowedOrigins));
        }
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        if (allowedOrigins.length == 0) {
            return;
        }
        registry.addMapping("/api/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .maxAge(3600);
    }
}