package com.yichen.drama.admin;

import com.fasterxml.jackson.databind.JsonNode;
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
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 后台账号管理集成测试。
 * 为了把「只剩一个启用超管」测出确定性，用例开始时把库里其它后台账号临时停用，结束后按原样恢复。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P5-04 后台账号管理")
class AdminAccountIntegrationTest {

    private static final String PREFIX = "ycacct"; // 用前缀而非分隔符：用户名只允许字母数字下划线
    private static final String SUPER_NAME = PREFIX + "root";
    private static final String SUPER_PWD = "root-2026";
    private static final String OPERATOR_NAME = PREFIX + "op";
    private static final String OPERATOR_PWD = "oper-2026";
    /** 用例期间被我们临时停用的既有账号，结束时按原状态放回 */
    private static final Map<Long, Integer> TOUCHED = new HashMap<>();

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private AdminUserMapper adminUserMapper;
    @Autowired
    private JdbcTemplate jdbc;

    private long superId;
    private long operatorId;

    @BeforeEach
    void seed() {
        clean();
        // 临时停用所有既有账号，让「启用中的超管只剩一个」可控
        jdbc.queryForList("SELECT id, status FROM admin_user").forEach(row -> {
            long id = ((Number) row.get("id")).longValue();
            TOUCHED.putIfAbsent(id, ((Number) row.get("status")).intValue());
        });
        TOUCHED.keySet().forEach(id -> jdbc.update("UPDATE admin_user SET status = 2 WHERE id = ?", id));

        superId = insert(SUPER_NAME, SUPER_PWD, AdminRole.SUPER_ADMIN);
        operatorId = insert(OPERATOR_NAME, OPERATOR_PWD, AdminRole.OPERATOR);
    }

    @AfterEach
    void cleanup() {
        clean();
        TOUCHED.forEach((id, status) ->
                jdbc.update("UPDATE admin_user SET status = ? WHERE id = ?", status, id));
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
        // 先清审计（子查询依赖 admin_user 还在），再删账号
        jdbc.update("DELETE FROM admin_audit_log WHERE target_type = 'admin_user' AND target_id IN "
                + "(SELECT id FROM admin_user WHERE username LIKE ?)", PREFIX + "%");
        jdbc.update("DELETE FROM admin_user WHERE username LIKE ?", PREFIX + "%");
    }

    private String token(String username, String password) {
        ResponseEntity<JsonNode> resp = http.exchange("/api/v1/admin/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("username", username, "password", password), json()), JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data").path("token").asText();
    }

    private HttpHeaders json() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private HttpHeaders auth(String token) {
        HttpHeaders headers = json();
        headers.setBearerAuth(token);
        return headers;
    }

    private ResponseEntity<JsonNode> list(String token, String keyword) {
        String url = "/api/v1/admin/admins?page=1&size=50"
                + (keyword == null ? "" : "&keyword=" + keyword);
        return http.exchange(url, HttpMethod.GET, new HttpEntity<>(auth(token)), JsonNode.class);
    }

    private ResponseEntity<JsonNode> create(String token, Map<String, Object> body) {
        return http.exchange("/api/v1/admin/admins", HttpMethod.POST,
                new HttpEntity<>(body, auth(token)), JsonNode.class);
    }

    private ResponseEntity<JsonNode> status(String token, long id, int value) {
        return http.exchange("/api/v1/admin/admins/" + id + "/status", HttpMethod.PUT,
                new HttpEntity<>(Map.of("status", value), auth(token)), JsonNode.class);
    }

    private ResponseEntity<JsonNode> role(String token, long id, String value) {
        return http.exchange("/api/v1/admin/admins/" + id + "/role", HttpMethod.PUT,
                new HttpEntity<>(Map.of("role", value), auth(token)), JsonNode.class);
    }

    private ResponseEntity<JsonNode> password(String token, long id, String value) {
        return http.exchange("/api/v1/admin/admins/" + id + "/password", HttpMethod.PUT,
                new HttpEntity<>(Map.of("password", value), auth(token)), JsonNode.class);
    }

    private Map<String, Object> account(String username, String role, String password) {
        Map<String, Object> body = new HashMap<>();
        body.put("username", username);
        body.put("displayName", username);
        body.put("role", role);
        body.put("password", password);
        return body;
    }

    @Test
    @DisplayName("运营令牌调账号管理全部 403，且不泄露账号列表")
    void operatorIsForbidden() {
        String token = token(OPERATOR_NAME, OPERATOR_PWD);

        ResponseEntity<JsonNode> resp = list(token, null);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(resp.getBody().path("code").asInt()).isEqualTo(20007);

        ResponseEntity<JsonNode> created = create(token,
                account(PREFIX + "evil", "SUPER_ADMIN", "evil-2026"));
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        assertThat(status(token, operatorId, 2).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(role(token, operatorId, "SUPER_ADMIN").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(password(token, superId, "hijack-2026").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("建号后列表可见，响应不带密码哈希")
    void listAndCreate() {
        String token = token(SUPER_NAME, SUPER_PWD);

        ResponseEntity<JsonNode> created = create(token, account(PREFIX + "op2", "OPERATOR", "op2-2026"));
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        long id = created.getBody().path("data").path("id").asLong();
        assertThat(id).isPositive();

        ResponseEntity<JsonNode> resp = list(token, PREFIX + "op2");
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode data = resp.getBody().path("data");
        assertThat(data.path("total").asInt()).isEqualTo(1);
        JsonNode row = data.path("list").get(0);
        assertThat(row.path("username").asText()).isEqualTo(PREFIX + "op2");
        assertThat(row.path("role").asText()).isEqualTo("OPERATOR");
        assertThat(row.path("status").asInt()).isEqualTo(1);
        assertThat(row.has("passwordHash")).isFalse();
        assertThat(row.toString()).doesNotContain("pbkdf2");
    }

    @Test
    @DisplayName("用户名忽略大小写判重；弱密码与非法用户名分别给 61005 / 10001")
    void createValidatesInput() {
        String token = token(SUPER_NAME, SUPER_PWD);

        assertThat(create(token, account(PREFIX + "dup", "OPERATOR", "dup-2026")).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> dup = create(token, account(PREFIX.toUpperCase() + "DUP", "OPERATOR", "dup-2026"));
        assertThat(dup.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(dup.getBody().path("code").asInt()).isEqualTo(61001);

        ResponseEntity<JsonNode> weak = create(token, account(PREFIX + "weak", "OPERATOR", "abcdefgh"));
        assertThat(weak.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(weak.getBody().path("code").asInt()).isEqualTo(61005);

        ResponseEntity<JsonNode> badName = create(token, account("ab", "OPERATOR", "abc-2026"));
        assertThat(badName.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(badName.getBody().path("code").asInt()).isEqualTo(10001);

        ResponseEntity<JsonNode> badRole = create(token, account(PREFIX + "root2", "ROOT", "abc-2026"));
        assertThat(badRole.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("停用自己被拒，降级别人与启用都正常")
    void selfProtection() {
        String token = token(SUPER_NAME, SUPER_PWD);

        ResponseEntity<JsonNode> self = status(token, superId, 2);
        assertThat(self.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(self.getBody().path("code").asInt()).isEqualTo(61002);

        // 停用别人没问题
        assertThat(status(token, operatorId, 2).getStatusCode()).isEqualTo(HttpStatus.OK);
        // 再启用回来
        assertThat(status(token, operatorId, 1).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("只剩一个启用超管时不能降级（含自己降级）；建第二个超管后放行")
    void lastSuperAdminProtected() {
        String token = token(SUPER_NAME, SUPER_PWD);

        ResponseEntity<JsonNode> demoteSelf = role(token, superId, "OPERATOR");
        assertThat(demoteSelf.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(demoteSelf.getBody().path("code").asInt()).isEqualTo(61003);

        // 也停不了仅剩的启用超管（换个说法：先建第二个超管，再降第一个就合法）
        ResponseEntity<JsonNode> created = create(token, account(PREFIX + "root2", "SUPER_ADMIN", "root2-2026"));
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(role(token, superId, "OPERATOR").getStatusCode()).isEqualTo(HttpStatus.OK);
        String roleInDb = jdbc.queryForObject("SELECT role FROM admin_user WHERE id = ?", String.class, superId);
        assertThat(roleInDb).isEqualTo("OPERATOR");
    }

    @Test
    @DisplayName("重置密码后旧密码失效、新密码可登录；旧会话仍在（已知遗留）")
    void resetPasswordTakesEffect() {
        String token = token(SUPER_NAME, SUPER_PWD);

        ResponseEntity<JsonNode> reset = password(token, operatorId, "newpass-2026");
        assertThat(reset.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> oldLogin = http.exchange("/api/v1/admin/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("username", OPERATOR_NAME, "password", OPERATOR_PWD), json()),
                JsonNode.class);
        assertThat(oldLogin.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<JsonNode> newLogin = http.exchange("/api/v1/admin/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("username", OPERATOR_NAME, "password", "newpass-2026"), json()),
                JsonNode.class);
        assertThat(newLogin.getStatusCode()).isEqualTo(HttpStatus.OK);

        // 弱密码重置被拒
        ResponseEntity<JsonNode> weak = password(token, operatorId, "12345678");
        assertThat(weak.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(weak.getBody().path("code").asInt()).isEqualTo(61005);
    }

    @Test
    @DisplayName("停用后登录 403，旧令牌调后台接口也 403")
    void statusBlocksLogin() {
        String operatorToken = token(OPERATOR_NAME, OPERATOR_PWD);
        String superToken = token(SUPER_NAME, SUPER_PWD);

        assertThat(status(superToken, operatorId, 2).getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> login = http.exchange("/api/v1/admin/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("username", OPERATOR_NAME, "password", OPERATOR_PWD), json()),
                JsonNode.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(login.getBody().path("code").asInt()).isEqualTo(20004);

        ResponseEntity<JsonNode> me = http.exchange("/api/v1/admin/auth/me", HttpMethod.GET,
                new HttpEntity<>(auth(operatorToken)), JsonNode.class);
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("不存在账号 404 61004")
    void unknownAccount() {
        String token = token(SUPER_NAME, SUPER_PWD);
        ResponseEntity<JsonNode> resp = status(token, 99_999_999L, 2);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(resp.getBody().path("code").asInt()).isEqualTo(61004);
    }

    @Test
    @DisplayName("四个写动作各落一条中文审计，且不含密码")
    void auditLogWritten() {
        String token = token(SUPER_NAME, SUPER_PWD);
        ResponseEntity<JsonNode> created = create(token, account(PREFIX + "audit", "OPERATOR", "audit-2026"));
        long id = created.getBody().path("data").path("id").asLong();

        status(token, id, 2);
        role(token, id, "SUPER_ADMIN");
        password(token, id, "audit2-2026");

        List<Map<String, Object>> logs = new ArrayList<>(jdbc.queryForList(
                "SELECT action, detail FROM admin_audit_log WHERE target_type = 'admin_user' AND target_id = ? "
                        + "ORDER BY id", String.valueOf(id)));
        assertThat(logs).extracting(m -> m.get("action"))
                .containsExactly("ADMIN_CREATE", "ADMIN_STATUS", "ADMIN_ROLE", "ADMIN_RESET_PASSWORD");
        assertThat(logs.get(0).get("detail")).asString().contains("新建");
        assertThat(logs.get(1).get("detail")).asString().contains("停用");
        assertThat(logs.get(2).get("detail")).asString().contains("运营→超管");
        assertThat(logs.get(3).get("detail")).asString().contains("重置密码");

        String all = logs.toString();
        assertThat(all).doesNotContain("audit-2026").doesNotContain("audit2-2026");
    }
}