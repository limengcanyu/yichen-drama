package com.yichen.drama.auth.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yichen.drama.common.security.PhoneCrypto;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 登录全链路打到真 MySQL + Redis（默认不跑）：
 * ./mvnw test -Dyc.it.auth=true -Dtest=AuthFlowIntegrationTest
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=false"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.auth", matches = "true")
class AuthFlowIntegrationTest {

    private static final String PHONE = "13900008888";

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private org.springframework.data.redis.core.StringRedisTemplate redis;

    @Autowired
    private PhoneCrypto phoneCrypto;

    private final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void cleanBefore() {
        cleanup();
    }

    @AfterEach
    void cleanAfter() {
        cleanup();
    }

    @Test
    @DisplayName("发码 → 登录自动注册 → /me → 刷新轮换 → 旧 refresh 失效")
    void loginRefreshRotate() throws Exception {
        String code = sendCode();

        JsonNode login = body(post("/api/v1/auth/login", Map.of("phone", PHONE, "code", code), null));
        String access = login.at("/data/accessToken").asText();
        String refresh = login.at("/data/refreshToken").asText();

        assertThat(access).isNotBlank();
        assertThat(refresh).isNotBlank();
        assertThat(login.at("/data/expiresIn").asLong()).isEqualTo(900L);
        assertThat(login.at("/data/user/nickname").asText()).isEqualTo("用户8888");
        assertThat(login.at("/data/user/phone").asText()).isEqualTo("139****8888");

        JsonNode me = body(exchange(HttpMethod.GET, "/api/v1/user/me", null, access));
        assertThat(me.at("/data/nickname").asText()).isEqualTo("用户8888");

        JsonNode refreshed = body(post("/api/v1/auth/refresh", Map.of("refreshToken", refresh), null));
        String newRefresh = refreshed.at("/data/refreshToken").asText();
        assertThat(newRefresh).isNotEqualTo(refresh);
        assertThat(refreshed.at("/data/accessToken").asText()).isNotBlank();

        // 旧 refresh 已轮换，再刷直接 20002
        ResponseEntity<String> replay = post("/api/v1/auth/refresh", Map.of("refreshToken", refresh), null);
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(body(replay).at("/code").asInt()).isEqualTo(20002);
    }

    @Test
    @DisplayName("未登录访问 /me 返回 401 + 20001")
    void meWithoutToken() throws Exception {
        ResponseEntity<String> resp = exchange(HttpMethod.GET, "/api/v1/user/me", null, null);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(body(resp).at("/code").asInt()).isEqualTo(20001);
    }

    @Test
    @DisplayName("refresh 不能当 access 用")
    void refreshTokenCannotCallMe() throws Exception {
        String code = sendCode();
        JsonNode login = body(post("/api/v1/auth/login", Map.of("phone", PHONE, "code", code), null));
        String refresh = login.at("/data/refreshToken").asText();

        ResponseEntity<String> resp = exchange(HttpMethod.GET, "/api/v1/user/me", null, refresh);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("验证码错误 20003，且被消费后不能复用")
    void wrongCodeThenReuse() throws Exception {
        String code = sendCode();

        ResponseEntity<String> wrong = post("/api/v1/auth/login",
                Map.of("phone", PHONE, "code", "000000"), null);
        assertThat(wrong.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(body(wrong).at("/code").asInt()).isEqualTo(20003);

        assertThat(post("/api/v1/auth/login", Map.of("phone", PHONE, "code", code), null)
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> reuse = post("/api/v1/auth/login",
                Map.of("phone", PHONE, "code", code), null);
        assertThat(reuse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("封禁用户登录返回 403 + 20004")
    void bannedUser() throws Exception {
        jdbc.update("INSERT INTO app_user (phone, nickname, status, deleted) VALUES (?, '老用户', 2, 0)", PHONE);
        String code = sendCode();

        ResponseEntity<String> resp = post("/api/v1/auth/login", Map.of("phone", PHONE, "code", code), null);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(body(resp).at("/code").asInt()).isEqualTo(20004);
    }

    @Test
    @DisplayName("退出登录后 refresh 立即失效")
    void logoutRevokesRefresh() throws Exception {
        String code = sendCode();
        JsonNode login = body(post("/api/v1/auth/login", Map.of("phone", PHONE, "code", code), null));
        String access = login.at("/data/accessToken").asText();
        String refresh = login.at("/data/refreshToken").asText();

        assertThat(post("/api/v1/auth/logout", Map.of(), access).getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> resp = post("/api/v1/auth/refresh", Map.of("refreshToken", refresh), null);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("手机号格式不对直接 10001")
    void invalidPhone() throws Exception {
        ResponseEntity<String> resp = post("/api/v1/auth/sms-code", Map.of("phone", "12345"), null);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(body(resp).at("/code").asInt()).isEqualTo(10001);
    }

    private String sendCode() throws Exception {
        JsonNode resp = body(post("/api/v1/auth/sms-code", Map.of("phone", PHONE), null));
        String code = resp.at("/data/debugCode").asText();
        assertThat(code).hasSize(6);
        return code;
    }

    private ResponseEntity<String> post(String path, Map<String, ?> payload, String token) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return http.postForEntity(path, new HttpEntity<>(json.writeValueAsString(payload), headers), String.class);
    }

    private ResponseEntity<String> exchange(HttpMethod method, String path, Object payload, String token)
            throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        String body = payload == null ? null : json.writeValueAsString(payload);
        return http.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    private JsonNode body(ResponseEntity<String> resp) throws Exception {
        return json.readTree(resp.getBody());
    }

    private void cleanup() {
        jdbc.update("DELETE FROM app_user WHERE phone_hash = ? OR phone = ?",
                phoneCrypto.hash(PHONE), PHONE);
        redis.delete(java.util.List.of(
                "yc:v1:sms:code:" + PHONE,
                "yc:v1:sms:interval:" + PHONE,
                "yc:v1:sms:fail:" + PHONE,
                "yc:v1:sms:lock:" + PHONE));
        redis.keys("yc:v1:sms:daily:" + PHONE + "*").forEach(redis::delete);
        redis.keys("yc:v1:auth:refresh:*").forEach(redis::delete);
    }
}