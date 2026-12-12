package com.yichen.drama.common.ratelimit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yichen.drama.auth.domain.JwtProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 限流打到真 Redis（默认不跑）：
 * ./mvnw test -Dyc.it.redis=true -Dtest=RateLimitIntegrationTest
 *
 * <p>阈值在 properties 里压到 2/分，覆盖成小阈值才能在一个用例里打满；
 * local 配置里的 10 万是给其它测试用的，不会影响这里。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=false",
        "yichen.drama.rate-limit.enabled=true",
        "yichen.drama.rate-limit.default-per-minute=2",
        "yichen.drama.rate-limit.write-per-minute=2",
        "yichen.drama.rate-limit.sensitive-per-minute=2"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.redis", matches = "true")
class RateLimitIntegrationTest {

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private JwtProvider jwtProvider;

    private final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void cleanBefore() {
        cleanKeys();
    }

    @AfterEach
    void cleanAfter() {
        cleanKeys();
    }

    /** 固定窗口在分钟边界会重置计数；距窗口结束不到 6 秒就先等过去，避免用例偶发失败 */
    private void awaitFreshWindow() {
        long left = 60 - (System.currentTimeMillis() / 1000 % 60);
        if (left > 6) {
            return;
        }
        try {
            Thread.sleep((left + 1) * 1000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void cleanKeys() {
        Set<String> keys = redis.keys("yc:v1:rate:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    private ResponseEntity<String> get(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    @Test
    @DisplayName("超过阈值返回 429 与 10002")
    void exceedReturns429() throws Exception {
        awaitFreshWindow();
        assertThat(get("/api/v1/content/dramas", null).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get("/api/v1/content/dramas", null).getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> third = get("/api/v1/content/dramas", null);
        assertThat(third.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        JsonNode body = json.readTree(third.getBody());
        assertThat(body.get("code").asInt()).isEqualTo(10002);
        assertThat(body.get("message").asText()).contains("秒后再试");
    }

    @Test
    @DisplayName("按接口隔离：一个接口打满不影响另一个")
    void differentEndpointsIsolated() {
        awaitFreshWindow();
        get("/api/v1/content/dramas", null);
        get("/api/v1/content/dramas", null);
        assertThat(get("/api/v1/content/dramas", null).getStatusCode())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        // 同一身份、不同接口，也有自己的计数
        assertThat(get("/api/v1/content/rankings?type=hot", null).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("路径里的 id 归一，换 id 绕不过去")
    void pathIdNormalized() {
        awaitFreshWindow();
        // 两个不存在的剧：都会 404，但计数共享同一个桶
        get("/api/v1/content/dramas/900001", null);
        get("/api/v1/content/dramas/900002", null);

        assertThat(get("/api/v1/content/dramas/900003", null).getStatusCode())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    @DisplayName("登录用户按 uid 计数，互不影响")
    void loggedInUsersIsolated() {
        awaitFreshWindow();
        String tokenA = jwtProvider.issueAccess(9601001L).value();
        String tokenB = jwtProvider.issueAccess(9601002L).value();

        get("/api/v1/content/rankings?type=hot", tokenA);
        get("/api/v1/content/rankings?type=hot", tokenA);
        assertThat(get("/api/v1/content/rankings?type=hot", tokenA).getStatusCode())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        // B 的额度没被动过
        assertThat(get("/api/v1/content/rankings?type=hot", tokenB).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }
}