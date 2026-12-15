package com.yichen.drama.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.yichen.drama.admin.domain.AdminRole;
import com.yichen.drama.admin.domain.PasswordHasher;
import com.yichen.drama.admin.entity.AdminUserEntity;
import com.yichen.drama.admin.mapper.AdminUserMapper;
import com.yichen.drama.admin.service.AdminAuthService;
import com.yichen.drama.auth.domain.JwtProvider;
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

/** 后台登录与令牌边界：后台令牌不能进观众接口，观众令牌不能进后台。 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P5-01 后台账号与 RBAC")
class AdminAuthIntegrationTest {

    private static final String USERNAME = "yc-test-admin";
    private static final String PASSWORD = "yc-test-password";

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private AdminUserMapper adminUserMapper;
    @Autowired
    private AdminAuthService adminAuthService;
    @Autowired
    private JwtProvider jwtProvider;
    @Autowired
    private JdbcTemplate jdbc;

    private long adminId;

    @BeforeEach
    void seed() {
        clean();
        AdminUserEntity admin = new AdminUserEntity();
        admin.setUsername(USERNAME);
        admin.setPasswordHash(PasswordHasher.hash(PASSWORD));
        admin.setDisplayName("测试运营");
        admin.setRole(AdminRole.OPERATOR.name());
        admin.setStatus(1);
        adminUserMapper.insert(admin);
        adminId = admin.getId();
    }

    @AfterEach
    void cleanup() {
        clean();
    }

    private void clean() {
        jdbc.update("DELETE FROM admin_user WHERE username = ?", USERNAME);
    }

    private ResponseEntity<JsonNode> login(String username, String password) {
        return http.exchange("/api/v1/admin/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("username", username, "password", password), json()),
                JsonNode.class);
    }

    private HttpHeaders json() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private String tokenOf(ResponseEntity<JsonNode> resp) {
        return resp.getBody().path("data").path("token").asText();
    }

    private ResponseEntity<JsonNode> me(String token) {
        HttpHeaders headers = new HttpHeaders();
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return http.exchange("/api/v1/admin/auth/me", HttpMethod.GET,
                new HttpEntity<>(headers), JsonNode.class);
    }

    @Test
    @DisplayName("登录成功：返回令牌、角色与显示名，回填最近登录时间")
    void loginSucceeds() {
        ResponseEntity<JsonNode> resp = login(USERNAME, PASSWORD);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode data = resp.getBody().path("data");
        assertThat(data.path("token").asText()).isNotBlank();
        assertThat(data.path("role").asText()).isEqualTo("OPERATOR");
        assertThat(data.path("displayName").asText()).isEqualTo("测试运营");
        assertThat(data.path("expiresAt").asLong()).isGreaterThan(System.currentTimeMillis());
        // 运营只拿到两项写权限，删除与账号管理不在清单里
        assertThat(data.path("capabilities").isArray()).isTrue();
        assertThat(capabilitiesOf(data)).containsExactlyInAnyOrder("CONTENT_WRITE", "COLLECTION_WRITE");

        String lastLogin = jdbc.queryForObject(
                "SELECT last_login_at FROM admin_user WHERE id = ?", String.class, adminId);
        assertThat(lastLogin).isNotNull();
    }

    @Test
    @DisplayName("密码错与账号不存在同文案 401，不泄露账号是否存在")
    void loginRejectsWrongCredentials() {
        ResponseEntity<JsonNode> wrong = login(USERNAME, "bad-password");
        ResponseEntity<JsonNode> missing = login("no-such-admin", "bad-password");

        assertThat(wrong.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(wrong.getBody().path("code").asInt()).isEqualTo(20006);
        assertThat(missing.getBody().path("code").asInt()).isEqualTo(20006);
        assertThat(wrong.getBody().path("message").asText())
                .isEqualTo(missing.getBody().path("message").asText());
    }

    @Test
    @DisplayName("停用账号：登录 403，之前签发的令牌也立刻失效")
    void disabledAdminIsBlocked() {
        String token = tokenOf(login(USERNAME, PASSWORD));
        jdbc.update("UPDATE admin_user SET status = 2 WHERE id = ?", adminId);

        assertThat(login(USERNAME, PASSWORD).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        ResponseEntity<JsonNode> me = me(token);
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(me.getBody().path("code").asInt()).isEqualTo(20004);
    }

    @Test
    @DisplayName("/me：后台令牌可用，无令牌与观众令牌都 401")
    void meRequiresAdminToken() {
        String token = tokenOf(login(USERNAME, PASSWORD));

        ResponseEntity<JsonNode> ok = me(token);
        assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ok.getBody().path("data").path("username").asText()).isEqualTo(USERNAME);
        assertThat(ok.getBody().path("data").path("role").asText()).isEqualTo("OPERATOR");
        assertThat(capabilitiesOf(ok.getBody().path("data"))).containsExactlyInAnyOrder("CONTENT_WRITE", "COLLECTION_WRITE");

        assertThat(me(null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(me(jwtProvider.issueAccess(9803001L).value()).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private static java.util.List<String> capabilitiesOf(JsonNode data) {
        java.util.List<String> codes = new java.util.ArrayList<>();
        data.path("capabilities").forEach(node -> codes.add(node.asText()));
        return codes;
    }

    @Test
    @DisplayName("后台令牌不能调观众接口")
    void adminTokenCannotUseUserApi() {
        String token = tokenOf(login(USERNAME, PASSWORD));
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);

        ResponseEntity<JsonNode> resp = http.exchange("/api/v1/user/me", HttpMethod.GET,
                new HttpEntity<>(headers), JsonNode.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("角色以库为准：库里改成超管，旧令牌立刻按超管算")
    void roleComesFromDatabase() {
        String token = tokenOf(login(USERNAME, PASSWORD));
        assertThat(me(token).getBody().path("data").path("role").asText()).isEqualTo("OPERATOR");

        jdbc.update("UPDATE admin_user SET role = 'SUPER_ADMIN' WHERE id = ?", adminId);

        assertThat(me(token).getBody().path("data").path("role").asText()).isEqualTo("SUPER_ADMIN");
    }

    @Test
    @DisplayName("表为空时启动引导建超管；已有账号时不动")
    void bootstrapCreatesOnlyWhenEmpty() {
        jdbc.update("DELETE FROM admin_user");
        adminAuthService.bootstrap();

        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM admin_user", Long.class);
        assertThat(count).isEqualTo(1);
        String role = jdbc.queryForObject("SELECT role FROM admin_user", String.class);
        assertThat(role).isEqualTo("SUPER_ADMIN");

        // 再跑一次不重复建
        adminAuthService.bootstrap();
        Long again = jdbc.queryForObject("SELECT COUNT(*) FROM admin_user", Long.class);
        assertThat(again).isEqualTo(1);

        jdbc.update("DELETE FROM admin_user");
    }
}