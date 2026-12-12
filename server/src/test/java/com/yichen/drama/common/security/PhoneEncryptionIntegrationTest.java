package com.yichen.drama.common.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yichen.drama.user.service.UserService;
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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P6-05 手机号加密：真库 + 真 Redis 跑。
 * ./mvnw test -Dyc.it.db=true -Dyc.it.redis=true -Dtest=PhoneEncryptionIntegrationTest
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=false"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P6-05 手机号加密存储")
class PhoneEncryptionIntegrationTest {

    private static final String PHONE = "13900009901";

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private PhoneCrypto phoneCrypto;
    @Autowired
    private UserService userService;

    private final ObjectMapper json = new ObjectMapper();
    private final Set<Long> createdUids = new HashSet<>();

    @BeforeEach
    void cleanBefore() {
        clean();
    }

    @AfterEach
    void cleanAfter() {
        clean();
    }

    @Test
    @DisplayName("注册后库里只有摘要与密文，/me 仍显示脱敏号")
    void registersWithCipherOnly() throws Exception {
        Login login = login(PHONE);

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT phone, phone_hash, phone_cipher FROM app_user WHERE id = ?", login.uid());
        assertThat((String) row.get("phone")).isEqualTo("enc:" + login.uid());
        assertThat((String) row.get("phone_hash")).isEqualTo(phoneCrypto.hash(PHONE)).hasSize(64);
        assertThat((String) row.get("phone_cipher")).startsWith("v1.");
        assertThat(login.body().at("/data/accessToken").asText()).isNotBlank();

        JsonNode me = body(exchange(HttpMethod.GET, "/api/v1/user/me", login.accessToken()));
        assertThat(me.at("/data/phone").asText()).isEqualTo("139****9901");
    }

    @Test
    @DisplayName("同一手机号二次登录复用同一账号，不新增行")
    void samePhoneReusesAccount() throws Exception {
        Login first = login(PHONE);
        clearSmsLimit(PHONE);
        Login second = login(PHONE);

        assertThat(second.uid()).isEqualTo(first.uid());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM app_user WHERE phone_hash = ?",
                Integer.class, phoneCrypto.hash(PHONE))).isEqualTo(1);
    }

    @Test
    @DisplayName("注销后摘要与密文都清空，原号可注册出新账号")
    void deletionWipesCipher() throws Exception {
        Login login = login(PHONE);
        String code = deleteCode(login.accessToken());

        ResponseEntity<String> resp = post("/api/v1/user/delete",
                Map.of("code", code, "confirm", "注销账号"), login.accessToken());
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT phone, phone_hash, phone_cipher, status FROM app_user WHERE id = ?", login.uid());
        assertThat((String) row.get("phone")).isEqualTo("del:" + login.uid());
        assertThat(row.get("phone_hash")).isNull();
        assertThat(row.get("phone_cipher")).isNull();

        clearSmsLimit(PHONE);
        Login again = login(PHONE);
        createdUids.add(again.uid());
        assertThat(again.uid()).isNotEqualTo(login.uid());
    }

    @Test
    @DisplayName("后台批量取号：解密后再脱敏，已注销用户不出现在结果里")
    void maskedPhonesFromCipher() throws Exception {
        Login login = login(PHONE);

        assertThat(userService.maskedPhones(List.of(login.uid())))
                .containsEntry(login.uid(), "139****9901");

        jdbc.update("UPDATE app_user SET status = 3, deleted = 1 WHERE id = ?", login.uid());
        assertThat(userService.maskedPhones(List.of(login.uid()))).isEmpty();
    }

    // ---------- helpers ----------

    private record Login(long uid, JsonNode body, String accessToken) {
    }

    private Login login(String phone) throws Exception {
        String code = sendCode(phone);
        JsonNode login = body(post("/api/v1/auth/login", Map.of("phone", phone, "code", code), null));
        long uid = login.at("/data/user/id").asLong();
        createdUids.add(uid);
        return new Login(uid, login, login.at("/data/accessToken").asText());
    }

    private String sendCode(String phone) throws Exception {
        JsonNode resp = body(post("/api/v1/auth/sms-code", Map.of("phone", phone), null));
        String code = resp.at("/data/debugCode").asText();
        assertThat(code).hasSize(6);
        return code;
    }

    private String deleteCode(String token) throws Exception {
        // 登录刚发过码，60 秒间隔键还在：注销发码前手动清掉
        redis.delete("yc:v1:sms:interval:" + PHONE);
        JsonNode resp = body(post("/api/v1/user/delete-code", Map.of(), token));
        return resp.at("/data/debugCode").asText();
    }

    private ResponseEntity<String> post(String path, Map<String, ?> payload, String token) throws Exception {
        return exchange(HttpMethod.POST, path, payload, token);
    }

    private ResponseEntity<String> exchange(HttpMethod method, String path, Object payload, String token)
            throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        String raw = payload == null ? null : json.writeValueAsString(payload);
        return http.exchange(path, method, new HttpEntity<>(raw, headers), String.class);
    }

    private ResponseEntity<String> exchange(HttpMethod method, String path, String token) throws Exception {
        return exchange(method, path, null, token);
    }

    private JsonNode body(ResponseEntity<String> resp) throws Exception {
        return json.readTree(resp.getBody());
    }

    /** 发码有 60 秒频控，同一用例内第二次发码前先清掉。 */
    private void clearSmsLimit(String phone) {
        redis.delete("yc:v1:sms:interval:" + phone);
        redis.delete("yc:v1:sms:code:" + phone);
        redis.delete("yc:v1:sms:fail:" + phone);
        redis.delete("yc:v1:sms:lock:" + phone);
        redis.keys("yc:v1:sms:daily:" + phone + "*").forEach(redis::delete);
    }

    private void clean() {
        for (long uid : createdUids) {
            // 登录会发新人赠币，币表先清再删用户，避免污染看板按日统计
            jdbc.update("DELETE FROM coin_flow WHERE uid = ?", uid);
            jdbc.update("DELETE FROM coin_account WHERE uid = ?", uid);
            jdbc.update("DELETE FROM app_user WHERE id = ?", uid);
        }
        createdUids.clear();
        jdbc.update("DELETE FROM app_user WHERE phone_hash = ?", phoneCrypto.hash(PHONE));
        clearSmsLimit(PHONE);
        redis.keys("yc:v1:auth:refresh:*").forEach(redis::delete);
    }
}