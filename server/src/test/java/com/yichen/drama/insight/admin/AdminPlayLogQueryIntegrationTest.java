package com.yichen.drama.insight.admin;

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

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P6-04 播放明细查询与导出：真库跑。
 * ./mvnw test -Dyc.it.db=true -Dtest=AdminPlayLogQueryIntegrationTest
 *
 * 自建剧/集/用户/明细，uid 用 9900xx 段，结束后整段清掉，不碰演示数据。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=false"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P6-04 播放明细查询与导出")
class AdminPlayLogQueryIntegrationTest {

    private static final String ADMIN_NAME = "yclogadmin";
    private static final String ADMIN_PWD = "log-2026";
    private static final long UID = 990001L;
    private static final long DELETED_UID = 990002L;
    private static final String PHONE = "13912341234";
    private static final String DELETED_PHONE = "13988889999";
    /** 故意带逗号，验证 CSV 转义 */
    private static final String DRAMA_TITLE = "测试剧,带逗号";
    private static final LocalDateTime DAY_10 = LocalDateTime.of(2026, 12, 10, 21, 0);
    private static final LocalDateTime DAY_11 = LocalDateTime.of(2026, 12, 11, 9, 30);
    private static final LocalDateTime DAY_12 = LocalDateTime.of(2026, 12, 12, 10, 0);

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private AdminUserMapper adminUserMapper;
    @Autowired
    private JdbcTemplate jdbc;

    private long dramaA;
    private long dramaB;
    private String token;

    @BeforeEach
    void seed() {
        clean();
        dramaA = insertDrama("yclog-a", DRAMA_TITLE);
        dramaB = insertDrama("yclog-b", "另一部剧");
        long episodeA = insertEpisode(dramaA, 1);
        long episodeB = insertEpisode(dramaB, 1);

        insertUser(UID, PHONE);
        // 已注销用户：软删 + phone 占位，查不到手机号但明细仍在
        insertUser(DELETED_UID, "del:" + DELETED_UID);
        jdbc.update("UPDATE app_user SET deleted = 1, status = 3 WHERE id = ?", DELETED_UID);

        insertLog(UID, dramaA, episodeA, 1, DAY_10, 300, 1);
        insertLog(UID, dramaA, episodeA, 2, DAY_11, 120, 0);
        insertLog(UID, dramaB, episodeB, 1, DAY_12, 90, 0);
        insertLog(DELETED_UID, dramaA, episodeA, 3, DAY_12, 60, 0);
        // 区间外的一条：查 12-10~12-11 时不能被带出来
        insertLog(UID, dramaA, episodeA, 4, LocalDateTime.of(2026, 12, 5, 8, 0), 10, 0);

        insertAdmin();
        token = login();
    }

    @AfterEach
    void cleanup() {
        clean();
    }

    private void clean() {
        jdbc.update("DELETE FROM play_log WHERE uid BETWEEN 990001 AND 990099");
        jdbc.update("DELETE FROM episode WHERE drama_id IN (SELECT id FROM drama WHERE slug LIKE 'yclog-%')");
        jdbc.update("DELETE FROM drama WHERE slug LIKE 'yclog-%'");
        jdbc.update("DELETE FROM app_user WHERE id BETWEEN 990001 AND 990099");
        jdbc.update("DELETE FROM admin_user WHERE username = ?", ADMIN_NAME);
    }

    private long insertDrama(String slug, String title) {
        jdbc.update("INSERT INTO drama (title, slug, total_episodes, status) VALUES (?, ?, 1, 1)",
                title, slug);
        return jdbc.queryForObject("SELECT id FROM drama WHERE slug = ?", Long.class, slug);
    }

    private long insertEpisode(long dramaId, int no) {
        jdbc.update("INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status) "
                + "VALUES (?, ?, ?, 300, 1, 0, 1)", dramaId, no, "第" + no + "集");
        return jdbc.queryForObject("SELECT id FROM episode WHERE drama_id = ? AND no = ?",
                Long.class, dramaId, no);
    }

    private void insertUser(long id, String phone) {
        jdbc.update("INSERT INTO app_user (id, phone, nickname, status, deleted) VALUES (?, ?, ?, 1, 0)",
                id, phone, "用户" + id);
    }

    private void insertLog(long uid, long dramaId, long episodeId, int episodeNo,
                           LocalDateTime startedAt, int positionSec, int finished) {
        jdbc.update("INSERT INTO play_log (uid, drama_id, episode_id, episode_no, started_at, last_at, "
                        + "max_position_sec, duration_sec, finished) VALUES (?, ?, ?, ?, ?, ?, ?, 300, ?)",
                uid, dramaId, episodeId, episodeNo, startedAt, startedAt.plusMinutes(5), positionSec, finished);
    }

    private void insertAdmin() {
        AdminUserEntity admin = new AdminUserEntity();
        admin.setUsername(ADMIN_NAME);
        admin.setPasswordHash(PasswordHasher.hash(ADMIN_PWD));
        admin.setDisplayName("日志测试管理员");
        admin.setRole(AdminRole.OPERATOR.name());
        admin.setStatus(1);
        adminUserMapper.insert(admin);
    }

    private String login() {
        ResponseEntity<JsonNode> resp = http.exchange("/api/v1/admin/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("username", ADMIN_NAME, "password", ADMIN_PWD), json()), JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data").path("token").asText();
    }

    private HttpHeaders json() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private HttpHeaders auth() {
        HttpHeaders headers = json();
        headers.setBearerAuth(token);
        return headers;
    }

    private ResponseEntity<JsonNode> query(String query) {
        return http.exchange("/api/v1/admin/play-logs?" + query, HttpMethod.GET,
                new HttpEntity<>(auth()), JsonNode.class);
    }

    private ResponseEntity<byte[]> export(String query) {
        return http.exchange("/api/v1/admin/play-logs/export?" + query, HttpMethod.GET,
                new HttpEntity<>(auth()), byte[].class);
    }

    @Test
    @DisplayName("按剧与日期过滤，按开始时间倒序")
    void filtersByDramaAndDate() {
        ResponseEntity<JsonNode> resp = query("dramaId=" + dramaA + "&dateFrom=2026-12-10&dateTo=2026-12-11");
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode data = resp.getBody().path("data");
        assertThat(data.path("total").asInt()).isEqualTo(2);
        JsonNode first = data.path("list").get(0);
        assertThat(first.path("episodeNo").asInt()).isEqualTo(2); // 12-11 的排前面
        assertThat(first.path("dramaTitle").asText()).isEqualTo(DRAMA_TITLE);
        assertThat(data.path("list").get(1).path("episodeNo").asInt()).isEqualTo(1);
    }

    @Test
    @DisplayName("uid 与完播同时生效，手机号脱敏")
    void filtersByUidAndFinished() {
        ResponseEntity<JsonNode> resp = query("uid=" + UID + "&finished=1"
                + "&dateFrom=2026-12-10&dateTo=2026-12-12");
        JsonNode data = resp.getBody().path("data");
        assertThat(data.path("total").asInt()).isEqualTo(1);
        JsonNode row = data.path("list").get(0);
        assertThat(row.path("uid").asLong()).isEqualTo(UID);
        assertThat(row.path("phone").asText()).isEqualTo("139****1234");
        assertThat(row.path("maxPositionSec").asInt()).isEqualTo(300);
        assertThat(row.path("finished").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("已注销用户的明细仍可查，手机号为空")
    void deletedUserStillListed() {
        ResponseEntity<JsonNode> resp = query("uid=" + DELETED_UID + "&dateFrom=2026-12-12&dateTo=2026-12-12");
        JsonNode row = resp.getBody().path("data").path("list").get(0);
        assertThat(row.path("uid").asLong()).isEqualTo(DELETED_UID);
        assertThat(row.path("phone").isNull() || row.path("phone").asText().isEmpty()).isTrue();
        assertThat(row.path("dramaTitle").asText()).isEqualTo(DRAMA_TITLE);
    }

    @Test
    @DisplayName("缺日期、颠倒、超宽都 400")
    void rejectsBadRanges() {
        ResponseEntity<JsonNode> missing = query("dramaId=" + dramaA);
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(missing.getBody().path("code").asInt()).isEqualTo(10001);

        ResponseEntity<JsonNode> reversed = query("dateFrom=2026-12-12&dateTo=2026-12-10");
        assertThat(reversed.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<JsonNode> wide = query("dateFrom=2026-09-01&dateTo=2026-12-12");
        assertThat(wide.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(wide.getBody().path("message").asText()).contains("92");
    }

    @Test
    @DisplayName("导出 CSV：BOM、表头、行数一致、逗号剧名被引号包裹")
    void exportCsv() {
        ResponseEntity<byte[]> resp = export("dramaId=" + dramaA + "&dateFrom=2026-12-10&dateTo=2026-12-12");
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getHeaders().getContentType().toString()).contains("text/csv");
        assertThat(resp.getHeaders().getContentDisposition().getFilename())
                .isEqualTo("play-logs-2026-12-10_2026-12-12.csv");

        byte[] body = resp.getBody();
        assertThat(body).isNotNull();
        // UTF-8 BOM
        assertThat(body[0] & 0xFF).isEqualTo(0xEF);
        assertThat(body[1] & 0xFF).isEqualTo(0xBB);
        assertThat(body[2] & 0xFF).isEqualTo(0xBF);

        String csv = new String(body, StandardCharsets.UTF_8).substring(1); // 去掉 BOM
        String[] lines = csv.split("\r\n");
        assertThat(lines[0]).isEqualTo("会话ID,用户ID,手机号,剧名,集号,开始时间,最近上报,最远位置(秒),时长(秒),完播");
        // 12-10、12-11、12-12 三条（12-05 那条在区间外）
        assertThat(lines).hasSize(4);
        // 第一行是 12-12 的已注销用户（倒序），手机号列为空但明细照常导出
        assertThat(lines[1]).contains("\"测试剧,带逗号\"");
        assertThat(lines[1]).contains("990002,,");
        assertThat(csv).contains("139****1234");
        assertThat(lines).anyMatch(line -> line.endsWith("是"));
    }

    @Test
    @DisplayName("导出也要求日期范围")
    void exportRequiresRange() {
        ResponseEntity<byte[]> resp = export("dramaId=" + dramaA);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }
}