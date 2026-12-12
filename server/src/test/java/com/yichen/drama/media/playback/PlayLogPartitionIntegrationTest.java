package com.yichen.drama.media.playback;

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

import java.util.HashSet;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P6-06 play_log 分区健康检查：真库跑。
 * ./mvnw test -Dyc.it.db=true -Dtest=PlayLogPartitionIntegrationTest
 *
 * pmax 探活靠「往 2030 年插一行」触发——离当前足够远，永远落在兜底分区。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=false"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P6-06 play_log 分区健康检查")
class PlayLogPartitionIntegrationTest {

    private static final String SUPER_NAME = "ycpartsuper";
    private static final String SUPER_PWD = "part-2026a";
    private static final String OPERATOR_NAME = "ycpartop";
    private static final String OPERATOR_PWD = "part-2026b";
    private static final long UID = 991001L;
    private static final long LOG_ID = 9910001L;

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private AdminUserMapper adminUserMapper;
    @Autowired
    private JdbcTemplate jdbc;

    private String superToken;
    private String operatorToken;

    @BeforeEach
    void seed() {
        clean();
        insertAdmin(SUPER_NAME, SUPER_PWD, AdminRole.SUPER_ADMIN);
        insertAdmin(OPERATOR_NAME, OPERATOR_PWD, AdminRole.OPERATOR);
        superToken = login(SUPER_NAME, SUPER_PWD);
        operatorToken = login(OPERATOR_NAME, OPERATOR_PWD);
    }

    @AfterEach
    void cleanup() {
        clean();
    }

    @Test
    @DisplayName("状态自洽：pmax 存在；healthy 等于「没有缺口且 pmax 为空」")
    void statusIsConsistent() {
        ResponseEntity<JsonNode> resp = status(superToken);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode data = resp.getBody().path("data");
        assertThat(data.path("table").asText()).isEqualTo("play_log");
        assertThat(data.path("pmaxPresent").asBoolean()).isTrue();
        assertThat(data.path("existing")).isNotEmpty();
        assertThat(data.path("healthy").asBoolean())
                .isEqualTo(data.path("missing").isEmpty() && !data.path("pmaxHasData").asBoolean());
        assertThat(data.path("checkedAt").asLong()).isPositive();
    }

    @Test
    @DisplayName("有数据落进 pmax：状态立刻报不健康，清掉后恢复")
    void detectsPmaxData() {
        assertThat(status(superToken).getBody().path("data").path("pmaxHasData").asBoolean()).isFalse();

        jdbc.update("""
                INSERT INTO play_log (id, uid, drama_id, episode_id, episode_no, started_at, last_at,
                                      max_position_sec, duration_sec, finished)
                VALUES (?, ?, 9301, 9301001, 1, '2030-01-01 08:00:00.000', '2030-01-01 08:05:00.000', 10, 300, 0)
                """, LOG_ID, UID);

        JsonNode leaked = status(superToken).getBody().path("data");
        assertThat(leaked.path("pmaxHasData").asBoolean()).isTrue();
        assertThat(leaked.path("healthy").asBoolean()).isFalse();

        jdbc.update("DELETE FROM play_log WHERE uid = ?", UID);
        assertThat(status(superToken).getBody().path("data").path("healthy").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("运营只能看状态，跑修复被 403 拦住")
    void repairOnlySuperAdmin() {
        assertThat(status(operatorToken).getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> denied = repair(operatorToken);
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(denied.getBody().path("code").asInt()).isEqualTo(20007);
    }

    @Test
    @DisplayName("超管修复：返回状态且幂等，连跑两次分区集合不变")
    void repairIsIdempotent() {
        ResponseEntity<JsonNode> first = repair(superToken);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode firstData = first.getBody().path("data");

        ResponseEntity<JsonNode> second = repair(superToken);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode secondData = second.getBody().path("data");

        assertThat(new HashSet<>(names(secondData))).isEqualTo(new HashSet<>(names(firstData)));
        assertThat(secondData.path("pmaxPresent").asBoolean()).isTrue();
    }

    // ---------- helpers ----------

    private static java.util.List<String> names(JsonNode data) {
        java.util.List<String> list = new java.util.ArrayList<>();
        data.path("existing").forEach(node -> list.add(node.asText()));
        return list;
    }

    private ResponseEntity<JsonNode> status(String token) {
        return http.exchange("/api/v1/admin/play-log/partitions", HttpMethod.GET,
                new HttpEntity<>(auth(token)), JsonNode.class);
    }

    private ResponseEntity<JsonNode> repair(String token) {
        return http.exchange("/api/v1/admin/play-log/partitions/repair", HttpMethod.POST,
                new HttpEntity<>(auth(token)), JsonNode.class);
    }

    private void insertAdmin(String username, String password, AdminRole role) {
        AdminUserEntity admin = new AdminUserEntity();
        admin.setUsername(username);
        admin.setPasswordHash(PasswordHasher.hash(password));
        admin.setDisplayName(username);
        admin.setRole(role.name());
        admin.setStatus(1);
        adminUserMapper.insert(admin);
    }

    private String login(String username, String password) {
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

    private void clean() {
        jdbc.update("DELETE FROM play_log WHERE uid = ?", UID);
        jdbc.update("DELETE FROM admin_user WHERE username IN (?, ?)", SUPER_NAME, OPERATOR_NAME);
    }
}