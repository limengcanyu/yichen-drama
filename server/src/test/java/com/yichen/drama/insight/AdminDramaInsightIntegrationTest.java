package com.yichen.drama.insight;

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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P10-01 单剧洞察集成测试。
 * 自建一部剧 + 3 集 + 6 条播放会话 + 2 条解锁，断言接口数字与手算一致；
 * 一律今天的时间，落在当前月分区里，避免跨月跑挂。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P10-01 单剧洞察")
class AdminDramaInsightIntegrationTest {

    private static final String PREFIX = "ycins";
    private static final String PWD = "ins-2026";
    private static final String SLUG = "ycins-drama";

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private AdminUserMapper adminUserMapper;
    @Autowired
    private JdbcTemplate jdbc;

    private String superToken;
    private long dramaId;
    private long[] episodeIds = new long[3];

    @BeforeEach
    void seed() {
        cleanAdminAccounts();
        insertAdmin(PREFIX + "root", AdminRole.SUPER_ADMIN);
        insertAdmin(PREFIX + "op", AdminRole.OPERATOR);
        superToken = token(PREFIX + "root");
        seedDrama();
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM play_log WHERE drama_id = ?", dramaId);
        jdbc.update("DELETE FROM unlock_record WHERE drama_id = ?", dramaId);
        jdbc.update("DELETE FROM episode WHERE drama_id = ?", dramaId);
        jdbc.update("DELETE FROM drama WHERE id = ?", dramaId);
        cleanAdminAccounts();
    }

    private void seedDrama() {
        jdbc.update("""
                INSERT INTO drama (title, slug, total_episodes, status, published_at)
                VALUES (?, ?, 3, 1, NOW(3))
                """, "洞察测试剧", SLUG);
        dramaId = jdbc.queryForObject("SELECT id FROM drama WHERE slug = ?", Long.class, SLUG);

        insertEpisode(1, 1, 0L);
        insertEpisode(2, 0, 30L);
        insertEpisode(3, 0, 30L);

        // 第 1 集：3 人 4 次会话，1 次完播；第 2 集：2 人 2 次会话，1 次完播；第 3 集无人看
        insertPlay(9001L, 1, 30, 1);
        insertPlay(9001L, 1, 10, 0);
        insertPlay(9002L, 1, 15, 0);
        insertPlay(9003L, 1, 0, 0);
        insertPlay(9001L, 2, 30, 1);
        insertPlay(9002L, 2, 5, 0);

        insertUnlock(9001L, 2);
        insertUnlock(9002L, 2);
    }

    private void insertEpisode(int no, int free, long price) {
        jdbc.update("""
                INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status)
                VALUES (?, ?, ?, 30, ?, ?, 1)
                """, dramaId, no, "第 " + no + " 集", free, price);
        episodeIds[no - 1] = jdbc.queryForObject(
                "SELECT id FROM episode WHERE drama_id = ? AND no = ?", Long.class, dramaId, no);
    }

    private void insertPlay(long uid, int no, int position, int finished) {
        jdbc.update("""
                INSERT INTO play_log (uid, drama_id, episode_id, episode_no, started_at, last_at,
                                      max_position_sec, duration_sec, finished)
                VALUES (?, ?, ?, ?, NOW(3), NOW(3), ?, 30, ?)
                """, uid, dramaId, episodeIds[no - 1], no, position, finished);
    }

    private void insertUnlock(long uid, int no) {
        jdbc.update("""
                INSERT INTO unlock_record (uid, drama_id, episode_id, episode_no, coin_price, created_at)
                VALUES (?, ?, ?, ?, 30, NOW(3))
                """, uid, dramaId, episodeIds[no - 1], no);
    }

    private void insertAdmin(String username, AdminRole role) {
        AdminUserEntity admin = new AdminUserEntity();
        admin.setUsername(username);
        admin.setPasswordHash(PasswordHasher.hash(PWD));
        admin.setDisplayName(username);
        admin.setRole(role.name());
        admin.setStatus(1);
        adminUserMapper.insert(admin);
    }

    private void cleanAdminAccounts() {
        jdbc.update("DELETE FROM admin_user WHERE username LIKE ?", PREFIX + "%");
    }

    private String token(String username) {
        ResponseEntity<JsonNode> resp = http.exchange("/api/v1/admin/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("username", username, "password", PWD), json()), JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data").path("token").asText();
    }

    private HttpHeaders json() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private ResponseEntity<JsonNode> get(String token, String url) {
        HttpHeaders headers = json();
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return http.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    private JsonNode insight(String token) {
        ResponseEntity<JsonNode> resp = get(token, "/api/v1/admin/dramas/" + dramaId + "/insight?days=7");
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data");
    }

    // ---------- 用例 ----------

    @Test
    @DisplayName("卡片：剧名、总集数、免费集数")
    void card() {
        JsonNode drama = insight(superToken).path("drama");
        assertThat(drama.path("id").asLong()).isEqualTo(dramaId);
        assertThat(drama.path("title").asText()).isEqualTo("洞察测试剧");
        assertThat(drama.path("status").asInt()).isEqualTo(1);
        assertThat(drama.path("totalEpisodes").asInt()).isEqualTo(3);
        assertThat(drama.path("freeEpisodes").asInt()).isEqualTo(1);
    }

    @Test
    @DisplayName("汇总：播放 6 次、3 人、5 个用户×集、2 次完播、2 次解锁")
    void summary() {
        JsonNode summary = insight(superToken).path("summary");
        assertThat(summary.path("days").asInt()).isEqualTo(7);
        assertThat(summary.path("plays").asLong()).isEqualTo(6);
        assertThat(summary.path("users").asLong()).isEqualTo(3);
        assertThat(summary.path("episodes").asLong()).isEqualTo(5);
        assertThat(summary.path("finishes").asLong()).isEqualTo(2);
        assertThat(summary.path("unlocks").asLong()).isEqualTo(2);
        assertThat(summary.path("finishRate").asDouble()).isEqualTo(0.333);
        // (1 + 0.333 + 0.5 + 0 + 1 + 0.167) / 6 = 0.5
        assertThat(summary.path("avgProgress").asDouble()).isEqualTo(0.5);
    }

    @Test
    @DisplayName("分集：三集都出现，第 3 集没人看补 0 而不是消失")
    void episodesFillZero() {
        JsonNode list = insight(superToken).path("episodes");
        assertThat(list.size()).isEqualTo(3);
        for (int i = 0; i < 3; i++) {
            assertThat(list.get(i).path("no").asInt()).isEqualTo(i + 1);
        }
        JsonNode third = list.get(2);
        assertThat(third.path("plays").asLong()).isZero();
        assertThat(third.path("users").asLong()).isZero();
        assertThat(third.path("reachRate").asDouble()).isZero();
        assertThat(third.path("free").asBoolean()).isFalse();
        assertThat(third.path("coinPrice").asLong()).isEqualTo(30L);
    }

    @Test
    @DisplayName("到达率：第 1 集为 1.0，第 2 集 3 人里 2 人看过")
    void reachRate() {
        JsonNode list = insight(superToken).path("episodes");
        assertThat(list.get(0).path("reachRate").asDouble()).isEqualTo(1.0);
        assertThat(list.get(0).path("users").asLong()).isEqualTo(3);
        assertThat(list.get(1).path("reachRate").asDouble()).isEqualTo(0.667);
        assertThat(list.get(1).path("users").asLong()).isEqualTo(2);
        assertThat(list.get(1).path("unlocks").asLong()).isEqualTo(2);
    }

    @Test
    @DisplayName("分集口径：完播率与平均进度按本集会话算")
    void episodeMetrics() {
        JsonNode first = insight(superToken).path("episodes").get(0);
        assertThat(first.path("plays").asLong()).isEqualTo(4);
        assertThat(first.path("finishes").asLong()).isEqualTo(1);
        assertThat(first.path("finishRate").asDouble()).isEqualTo(0.25);
        // (1 + 0.333 + 0.5 + 0) / 4 = 0.458
        assertThat(first.path("avgProgress").asDouble()).isEqualTo(0.458);
    }

    @Test
    @DisplayName("序列：7 个连续日期，最后一天是今天，汇总与序列合计一致")
    void seriesShape() {
        JsonNode data = insight(superToken);
        JsonNode series = data.path("series");
        assertThat(series.size()).isEqualTo(7);
        LocalDate today = LocalDate.now();
        assertThat(series.get(6).path("date").asText()).isEqualTo(today.toString());
        assertThat(series.get(0).path("date").asText()).isEqualTo(today.minusDays(6).toString());

        long plays = 0;
        long unlocks = 0;
        for (JsonNode point : series) {
            plays += point.path("plays").asLong();
            unlocks += point.path("unlocks").asLong();
        }
        assertThat(plays).isEqualTo(data.path("summary").path("plays").asLong());
        assertThat(unlocks).isEqualTo(data.path("summary").path("unlocks").asLong());
    }

    @Test
    @DisplayName("没播放的日期补 0，不跳日期")
    void seriesFillZero() {
        JsonNode series = insight(superToken).path("series");
        for (int i = 1; i < series.size(); i++) {
            LocalDate prev = LocalDate.parse(series.get(i - 1).path("date").asText());
            LocalDate cur = LocalDate.parse(series.get(i).path("date").asText());
            assertThat(cur).isEqualTo(prev.plusDays(1));
            assertThat(series.get(i).path("plays").asLong()).isNotNegative();
        }
    }

    @Test
    @DisplayName("days 越界 400，边界 1 与 30 正常")
    void daysBounds() {
        assertThat(get(superToken, "/api/v1/admin/dramas/" + dramaId + "/insight?days=0").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get(superToken, "/api/v1/admin/dramas/" + dramaId + "/insight?days=31").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode one = get(superToken, "/api/v1/admin/dramas/" + dramaId + "/insight?days=1")
                .getBody().path("data");
        assertThat(one.path("series").size()).isEqualTo(1);
        JsonNode max = get(superToken, "/api/v1/admin/dramas/" + dramaId + "/insight?days=30")
                .getBody().path("data");
        assertThat(max.path("series").size()).isEqualTo(30);
    }

    @Test
    @DisplayName("剧不存在 404，未登录 401")
    void missingAndAnonymous() {
        assertThat(get(superToken, "/api/v1/admin/dramas/99999999/insight").getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get(null, "/api/v1/admin/dramas/" + dramaId + "/insight").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("运营账号也能看，不要求超管")
    void operatorAllowed() {
        String opToken = token(PREFIX + "op");
        ResponseEntity<JsonNode> resp = get(opToken, "/api/v1/admin/dramas/" + dramaId + "/insight");
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody().path("data").path("drama").path("id").asLong()).isEqualTo(dramaId);
    }

    @Test
    @DisplayName("空剧：全 0 但分集列表仍按集数给出")
    void emptyDrama() {
        jdbc.update("DELETE FROM play_log WHERE drama_id = ?", dramaId);
        jdbc.update("DELETE FROM unlock_record WHERE drama_id = ?", dramaId);
        JsonNode data = insight(superToken);
        assertThat(data.path("summary").path("plays").asLong()).isZero();
        assertThat(data.path("summary").path("users").asLong()).isZero();
        assertThat(data.path("summary").path("finishRate").asDouble()).isZero();
        assertThat(data.path("summary").path("avgProgress").asDouble()).isZero();
        assertThat(data.path("episodes").size()).isEqualTo(3);
        for (JsonNode row : data.path("episodes")) {
            assertThat(row.path("reachRate").asDouble()).isZero();
            assertThat(row.path("users").asLong()).isZero();
        }
    }

    @Test
    @DisplayName("区间外数据不计入")
    void outsideRangeIgnored() {
        jdbc.update("""
                INSERT INTO play_log (uid, drama_id, episode_id, episode_no, started_at, last_at,
                                      max_position_sec, duration_sec, finished)
                VALUES (?, ?, ?, 1, ?, ?, 30, 30, 1)
                """, 9999L, dramaId, episodeIds[0],
                LocalDateTime.now().minusDays(9), LocalDateTime.now().minusDays(9));
        JsonNode summary = get(superToken, "/api/v1/admin/dramas/" + dramaId + "/insight?days=7")
                .getBody().path("data").path("summary");
        // 9 天前的那条落在 7 天窗口外，人数仍是 3 不是 4
        assertThat(summary.path("users").asLong()).isEqualTo(3);
    }
}