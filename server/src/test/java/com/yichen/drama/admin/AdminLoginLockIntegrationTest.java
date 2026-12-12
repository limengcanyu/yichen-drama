package com.yichen.drama.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.yichen.drama.admin.domain.AdminLoginRules;
import com.yichen.drama.admin.domain.AdminRole;
import com.yichen.drama.admin.domain.PasswordHasher;
import com.yichen.drama.admin.entity.AdminUserEntity;
import com.yichen.drama.admin.mapper.AdminUserMapper;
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
 * P6-03 后台登录失败锁定：真库 + 真 Redis 跑。
 * ./mvnw test -Dyc.it.db=true -Dyc.it.redis=true -Dtest=AdminLoginLockIntegrationTest
 *
 * 每个用例用独立用户名并清掉自己的 Redis 键，互不干扰。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=false"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@EnabledIfSystemProperty(named = "yc.it.redis", matches = "true")
@DisplayName("P6-03 后台登录失败锁定")
class AdminLoginLockIntegrationTest {

    private static final String PREFIX = "yclock";
    private static final String NAME = PREFIX + "user";
    private static final String PWD = "lock-2026";
    private static final String SUPER_NAME = PREFIX + "root";
    private static final String SUPER_PWD = "root-2026";
    private static final int MAX_FAIL = AdminLoginRules.DEFAULT_MAX_FAIL;

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private AdminUserMapper adminUserMapper;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private StringRedisTemplate redis;

    private long userId;

    @BeforeEach
    void seed() {
        clean();
        userId = insert(NAME, PWD, AdminRole.OPERATOR);
    }

    @AfterEach
    void cleanup() {
        clean();
    }

    private long insert(String username, String password, AdminRole role) {
        AdminUserEntity admin = new AdminUserEntity();
        admin.setUsername(username);
        admin.setPasswordHash(PasswordHasher.hash(password));
        admin.setDisplayName(username);
        admin.setRole(role.name());
        admin.setStatus(1);
        adminUserMapper.insert(admin);
        return admin.getId();
    }

    private void clean() {
        jdbc.update("DELETE FROM admin_audit_log WHERE target_type = 'admin_user' AND target_id IN "
                + "(SELECT id FROM admin_user WHERE username LIKE ?)", PREFIX + "%");
        jdbc.update("DELETE FROM admin_user WHERE username LIKE ?", PREFIX + "%");
        redis.delete(AdminLoginRules.failKey(NAME));
        redis.delete(AdminLoginRules.lockKey(NAME));
        redis.delete(AdminLoginRules.failKey(SUPER_NAME));
        redis.delete(AdminLoginRules.lockKey(SUPER_NAME));
        redis.delete(AdminLoginRules.failKey(PREFIX + "ghost"));
        redis.delete(AdminLoginRules.lockKey(PREFIX + "ghost"));
    }

    private ResponseEntity<JsonNode> login(String username, String password) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange("/api/v1/admin/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("username", username, "password", password), headers), JsonNode.class);
    }

    /** 连续输错 n 次，返回最后一次响应。 */
    private ResponseEntity<JsonNode> failTimes(int n) {
        ResponseEntity<JsonNode> resp = null;
        for (int i = 1; i <= n; i++) {
            resp = login(NAME, "wrong-password-" + i);
            if (i < n) {
                assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
            }
        }
        return resp;
    }

    @Test
    @DisplayName("连续 5 次错密码即锁，锁定期内正确密码也拒登")
    void lockAfterMaxFail() {
        ResponseEntity<JsonNode> last = failTimes(MAX_FAIL);
        assertThat(last.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(last.getBody().path("code").asInt()).isEqualTo(61006);
        assertThat(last.getBody().path("message").asText()).contains("15 分钟");

        ResponseEntity<JsonNode> blocked = login(NAME, PWD);
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(blocked.getBody().path("code").asInt()).isEqualTo(61006);
    }

    @Test
    @DisplayName("成功登录清零计数：错 4 次再成功，之后仍能承受 4 次错")
    void successResetsCounter() {
        failTimes(MAX_FAIL - 1);
        assertThat(login(NAME, PWD).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(redis.hasKey(AdminLoginRules.failKey(NAME))).isFalse();

        failTimes(MAX_FAIL - 1);
        assertThat(login(NAME, PWD).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("不存在的用户名同样被锁，不泄露账号是否存在")
    void unknownUserAlsoLocked() {
        String ghost = PREFIX + "ghost";
        ResponseEntity<JsonNode> resp = null;
        for (int i = 1; i <= MAX_FAIL; i++) {
            resp = login(ghost, "whatever-" + i);
        }
        assertThat(resp).isNotNull();
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(resp.getBody().path("code").asInt()).isEqualTo(61006);
        // 与真实账号的失败提示完全一致（锁定前后都不透露存在性）
        assertThat(login(ghost, "whatever-x").getBody().path("code").asInt()).isEqualTo(61006);
    }

    @Test
    @DisplayName("锁定到期（删锁键）后可正常登录")
    void lockExpires() {
        failTimes(MAX_FAIL);
        assertThat(login(NAME, PWD).getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        // 模拟 15 分钟到期：Redis 键自然过期
        redis.delete(AdminLoginRules.lockKey(NAME));
        assertThat(login(NAME, PWD).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("超管重置密码顺手解锁，可立刻用新密码登录")
    void resetPasswordClearsLock() {
        insert(SUPER_NAME, SUPER_PWD, AdminRole.SUPER_ADMIN);
        String superToken = login(SUPER_NAME, SUPER_PWD).getBody().path("data").path("token").asText();

        failTimes(MAX_FAIL);
        assertThat(login(NAME, PWD).getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(superToken);
        ResponseEntity<JsonNode> reset = http.exchange("/api/v1/admin/admins/" + userId + "/password",
                HttpMethod.PUT, new HttpEntity<>(Map.of("password", "newpass-2026"), headers), JsonNode.class);
        assertThat(reset.getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(redis.hasKey(AdminLoginRules.lockKey(NAME))).isFalse();
        assertThat(login(NAME, "newpass-2026").getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("停用账号用正确密码登录不计数，也不锁")
    void bannedNotCounted() {
        jdbc.update("UPDATE admin_user SET status = 2 WHERE id = ?", userId);

        for (int i = 0; i < MAX_FAIL + 1; i++) {
            ResponseEntity<JsonNode> resp = login(NAME, PWD);
            assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(resp.getBody().path("code").asInt()).isEqualTo(20004);
        }
        assertThat(redis.hasKey(AdminLoginRules.failKey(NAME))).isFalse();
        assertThat(redis.hasKey(AdminLoginRules.lockKey(NAME))).isFalse();
    }
}