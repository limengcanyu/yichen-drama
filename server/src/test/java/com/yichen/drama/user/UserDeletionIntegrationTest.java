package com.yichen.drama.user;

import com.fasterxml.jackson.databind.JsonNode;
import com.yichen.drama.common.security.PhoneCrypto;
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

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P6-02 自助注销：真库 + 真 Redis 跑。
 * ./mvnw test -Dyc.it.db=true -Dyc.it.redis=true -Dtest=UserDeletionIntegrationTest
 *
 * 每个用例用自己的 uid/手机号，避开演示数据与 60 秒发码频控。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=false"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P6-02 自助注销账号")
class UserDeletionIntegrationTest {

    private static final long UID = 9601001L;
    private static final String PHONE = "13900009601";
    private static final long ZERO_UID = 9601002L;
    private static final String ZERO_PHONE = "13900009602";
    private static final int GIFT = 60;

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private PhoneCrypto phoneCrypto;

    @BeforeEach
    void seed() {
        clean();
        insertUser(UID, PHONE, 100);
        insertUser(ZERO_UID, ZERO_PHONE, 0);
        // 进度与追剧：注销后一条不留
        jdbc.update("""
                INSERT INTO play_record (uid, drama_id, episode_id, episode_no, position_sec, duration_sec,
                                         finished, created_at, updated_at)
                VALUES (?, 9301, 9301001, 1, 10, 120, 0, NOW(3), NOW(3))
                """, UID);
        jdbc.update("""
                INSERT INTO favorite (uid, drama_id, deleted, created_at, updated_at)
                VALUES (?, 9301, 0, NOW(3), NOW(3))
                """, UID);
    }

    @AfterEach
    void cleanup() {
        clean();
    }

    @Test
    @DisplayName("正常注销：进度删净、追剧逻辑删、余额清零并留流水、本人匿名化、旧令牌失效")
    void deletesAccount() {
        Login login = login(PHONE);
        String code = deleteCode(login.accessToken(), PHONE);

        ResponseEntity<JsonNode> resp = delete(login.accessToken(), code, "注销账号");

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        // 本人记录匿名化
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT phone, nickname, avatar_key, status, deleted, deleted_at FROM app_user WHERE id = ?",
                UID);
        assertThat(row.get("phone")).isEqualTo("del:" + UID);
        assertThat(row.get("nickname")).isEqualTo("已注销用户");
        assertThat(row.get("avatar_key")).isNull();
        assertThat(((Number) row.get("status")).intValue()).isEqualTo(3);
        assertThat(((Number) row.get("deleted")).intValue()).isEqualTo(1);
        assertThat(row.get("deleted_at")).isNotNull();
        // 个人信息删净
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM play_record WHERE uid = ?",
                Integer.class, UID)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM favorite WHERE uid = ? AND deleted = 0", Integer.class, UID)).isZero();
        // 余额作废并留流水：balance + SUM(amount) 仍然相等
        int balance = jdbc.queryForObject("SELECT balance FROM coin_account WHERE uid = ?",
                Integer.class, UID);
        int flowSum = jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM coin_flow WHERE uid = ?",
                Integer.class, UID);
        assertThat(balance).isZero();
        assertThat(flowSum).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM coin_flow WHERE uid = ? AND biz_type = 'WRITE_OFF'",
                Integer.class, UID)).isEqualTo(1);
        // 旧 access token 立刻进不来
        assertThat(get("/api/v1/user/me", login.accessToken()).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        // 旧 refresh 也已撤销
        ResponseEntity<JsonNode> refreshed = post("/api/v1/auth/refresh",
                Map.of("refreshToken", login.refreshToken()), null);
        assertThat(refreshed.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("手机号释放：注销后同号还能登录，得到新账号")
    void phoneReleased() {
        Login old = login(PHONE);
        String code = deleteCode(old.accessToken(), PHONE);
        assertThat(delete(old.accessToken(), code, "注销账号").getStatusCode()).isEqualTo(HttpStatus.OK);

        Login again = login(PHONE);

        assertThat(again.userId()).isNotEqualTo(UID);
        assertThat(jdbc.queryForObject("SELECT phone FROM app_user WHERE id = ?", String.class, UID))
                .isEqualTo("del:" + UID);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM app_user WHERE phone_hash = ?",
                Integer.class, phoneCrypto.hash(PHONE))).isEqualTo(1);
    }

    @Test
    @DisplayName("验证码错误：拒绝注销，账号与数据都还在")
    void rejectsWrongCode() {
        Login login = login(PHONE);

        ResponseEntity<JsonNode> resp = delete(login.accessToken(), "000000", "注销账号");

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getBody().path("code").asInt()).isEqualTo(20003);
        assertThat(jdbc.queryForObject("SELECT deleted FROM app_user WHERE id = ?", Integer.class, UID))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM play_record WHERE uid = ?",
                Integer.class, UID)).isEqualTo(1);
    }

    @Test
    @DisplayName("确认词不符：拒绝注销")
    void rejectsWrongConfirm() {
        Login login = login(PHONE);
        String code = deleteCode(login.accessToken(), PHONE);

        ResponseEntity<JsonNode> resp = delete(login.accessToken(), code, "注销");

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getBody().path("code").asInt()).isEqualTo(10001);
        assertThat(jdbc.queryForObject("SELECT deleted FROM app_user WHERE id = ?", Integer.class, UID))
                .isZero();
    }

    @Test
    @DisplayName("未登录调注销：401")
    void rejectsAnonymous() {
        ResponseEntity<JsonNode> resp = delete(null, "123456", "注销账号");

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(resp.getBody().path("code").asInt()).isEqualTo(20001);
    }

    @Test
    @DisplayName("余额为 0：不写清零流水")
    void zeroBalanceNoFlow() {
        Login login = login(ZERO_PHONE);
        String code = deleteCode(login.accessToken(), ZERO_PHONE);

        assertThat(delete(login.accessToken(), code, "注销账号").getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM coin_flow WHERE uid = ? AND biz_type = 'WRITE_OFF'",
                Integer.class, ZERO_UID)).isZero();
    }

    // ---------- helpers ----------

    private void insertUser(long uid, String phone, long balance) {
        jdbc.update("INSERT INTO app_user (id, phone, nickname, status, deleted) VALUES (?, ?, '注销测试', 1, 0)",
                uid, phone);
        jdbc.update("""
                INSERT INTO coin_account (uid, balance, total_earned, total_spent, version, created_at, updated_at)
                VALUES (?, ?, ?, 0, 0, NOW(3), NOW(3))
                """, uid, balance, balance);
        jdbc.update("""
                INSERT INTO coin_flow (uid, biz_type, biz_id, amount, balance_after, remark, created_at)
                VALUES (?, 'REGISTER_GIFT', ?, ?, ?, '测试初值', NOW(3))
                """, uid, String.valueOf(uid), balance, balance);
    }

    private void clean() {
        for (long uid : new long[]{UID, ZERO_UID}) {
            jdbc.update("DELETE FROM coin_flow WHERE uid = ?", uid);
            jdbc.update("DELETE FROM coin_account WHERE uid = ?", uid);
            jdbc.update("DELETE FROM play_record WHERE uid = ?", uid);
            jdbc.update("DELETE FROM favorite WHERE uid = ?", uid);
            jdbc.update("DELETE FROM app_user WHERE id = ?", uid);
        }
        // 手机号释放后新建的账号（id 未知）也清掉
        jdbc.update("DELETE FROM app_user WHERE phone_hash IN (?, ?) OR phone IN (?, ?)",
                phoneCrypto.hash(PHONE), phoneCrypto.hash(ZERO_PHONE), PHONE, ZERO_PHONE);
        String day = java.time.LocalDate.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd"));
        for (String phone : new String[]{PHONE, ZERO_PHONE}) {
            redis.delete("yc:v1:sms:interval:" + phone);
            redis.delete("yc:v1:sms:daily:" + phone + ":" + day);
            redis.delete("yc:v1:sms:fail:" + phone);
            redis.delete("yc:v1:sms:lock:" + phone);
            redis.delete("yc:v1:sms:code:" + phone);
        }
        redis.delete("yc:v1:auth:refresh:" + UID);
        redis.delete("yc:v1:auth:refresh:" + ZERO_UID);
    }

    private record Login(String accessToken, String refreshToken, long userId) {
    }

    private Login login(String phone) {
        redis.delete("yc:v1:sms:interval:" + phone);
        ResponseEntity<JsonNode> sms = post("/api/v1/auth/sms-code", Map.of("phone", phone), null);
        String code = sms.getBody().path("data").path("debugCode").asText();
        ResponseEntity<JsonNode> resp = post("/api/v1/auth/login",
                Map.of("phone", phone, "code", code), null);
        JsonNode body = resp.getBody();
        return new Login(body.path("data").path("accessToken").asText(),
                body.path("data").path("refreshToken").asText(),
                body.path("data").path("user").path("id").asLong());
    }

    private String deleteCode(String token, String phone) {
        // 登录刚发过码，60 秒间隔键还在：注销发码前手动清掉
        redis.delete("yc:v1:sms:interval:" + phone);
        ResponseEntity<JsonNode> resp = post("/api/v1/user/delete-code", Map.of(), token);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data").path("debugCode").asText();
    }

    private ResponseEntity<JsonNode> delete(String token, String code, String confirm) {
        return post("/api/v1/user/delete", Map.of("code", code, "confirm", confirm), token);
    }

    private ResponseEntity<JsonNode> get(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    private ResponseEntity<JsonNode> post(String path, Object body, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return http.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), JsonNode.class);
    }
}