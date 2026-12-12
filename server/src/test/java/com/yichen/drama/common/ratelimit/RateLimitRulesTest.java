package com.yichen.drama.common.ratelimit;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitRulesTest {

    @Test
    void 数字段归一成占位符() {
        assertThat(RateLimitRules.normalizePath("/api/v1/content/dramas/9301"))
                .isEqualTo("/api/v1/content/dramas/{id}");
        assertThat(RateLimitRules.normalizePath("/api/v1/play/9301/2"))
                .isEqualTo("/api/v1/play/{id}/{id}");
        // 非数字段保持原样
        assertThat(RateLimitRules.normalizePath("/api/v1/content/rankings"))
                .isEqualTo("/api/v1/content/rankings");
        assertThat(RateLimitRules.normalizePath(null)).isEqualTo("/");
    }

    @Test
    void 分档_登录与发码算敏感() {
        assertThat(RateLimitRules.bucketOf("POST", "/api/v1/auth/sms-code"))
                .isEqualTo(RateLimitRules.Bucket.SENSITIVE);
        assertThat(RateLimitRules.bucketOf("POST", "/api/v1/auth/login"))
                .isEqualTo(RateLimitRules.Bucket.SENSITIVE);
        assertThat(RateLimitRules.bucketOf("POST", "/api/v1/admin/auth/login"))
                .isEqualTo(RateLimitRules.Bucket.SENSITIVE);
    }

    @Test
    void 分档_refresh与logout仍算写档() {
        assertThat(RateLimitRules.bucketOf("POST", "/api/v1/auth/refresh"))
                .isEqualTo(RateLimitRules.Bucket.WRITE);
        assertThat(RateLimitRules.bucketOf("POST", "/api/v1/auth/logout"))
                .isEqualTo(RateLimitRules.Bucket.WRITE);
    }

    @Test
    void 分档_读与写() {
        assertThat(RateLimitRules.bucketOf("GET", "/api/v1/content/dramas"))
                .isEqualTo(RateLimitRules.Bucket.READ);
        assertThat(RateLimitRules.bucketOf("head", "/api/v1/content/dramas"))
                .isEqualTo(RateLimitRules.Bucket.READ);
        assertThat(RateLimitRules.bucketOf("POST", "/api/v1/user/favorites"))
                .isEqualTo(RateLimitRules.Bucket.WRITE);
        assertThat(RateLimitRules.bucketOf("DELETE", "/api/v1/user/favorites/1"))
                .isEqualTo(RateLimitRules.Bucket.WRITE);
    }

    @Test
    void 身份_登录用uid_匿名用ip() {
        assertThat(RateLimitRules.identity(9812106L, "10.0.0.1")).isEqualTo("uid:9812106");
        assertThat(RateLimitRules.identity(null, "10.0.0.1")).isEqualTo("ip:10.0.0.1");
        assertThat(RateLimitRules.identity(null, " ")).isEqualTo("ip:unknown");
        assertThat(RateLimitRules.identity(null, null)).isEqualTo("ip:unknown");
    }

    @Test
    void 客户端IP_信任代理时取首段() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("172.18.0.5");
        request.addHeader("X-Forwarded-For", " 203.0.113.7 , 172.18.0.5");

        assertThat(RateLimitRules.clientIp(request, true)).isEqualTo("203.0.113.7");
        // 不信任代理头时只认 remoteAddr，避免伪造头绕过限流
        assertThat(RateLimitRules.clientIp(request, false)).isEqualTo("172.18.0.5");
    }

    @Test
    void 客户端IP_代理头为空时回落remoteAddr() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("172.18.0.5");
        request.addHeader("X-Forwarded-For", "   ");

        assertThat(RateLimitRules.clientIp(request, true)).isEqualTo("172.18.0.5");
    }

    @Test
    void 窗口序号与重试秒数() {
        // 60 秒窗口：0-59 秒同一窗口
        assertThat(RateLimitRules.windowIndex(0, 60)).isEqualTo(0);
        assertThat(RateLimitRules.windowIndex(59, 60)).isEqualTo(0);
        assertThat(RateLimitRules.windowIndex(60, 60)).isEqualTo(1);

        assertThat(RateLimitRules.retryAfterSeconds(0, 60)).isEqualTo(60);
        assertThat(RateLimitRules.retryAfterSeconds(30, 60)).isEqualTo(30);
        assertThat(RateLimitRules.retryAfterSeconds(59, 60)).isEqualTo(1);
        // 窗口长度非法时按 60 兜底，不返回 0 或负数
        assertThat(RateLimitRules.retryAfterSeconds(10, 0)).isEqualTo(50);
    }

    @Test
    void key拼装含身份桶名路径与窗口() {
        String key = RateLimitRules.key("ip:127.0.0.1", "read", "/api/v1/content/dramas/9301", 28888);
        assertThat(key).isEqualTo("yc:v1:rate:ip:127.0.0.1:read:/api/v1/content/dramas/{id}:28888");
    }
}