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

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P10-02 付费墙漏斗集成测试。
 *
 * 数据是按「每一步砍掉一批人」设计的，用来验证严格交集而不是各步独立计数：
 * 详情 4 人 → 播放 3 人 → 看到墙 3 人 → 点解锁 2 人 → 解锁成功 2 人 → 充值 1 人。
 * 另有一个只充值、没在本剧露过面的人，必须被排除。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P10-02 付费墙漏斗")
class FunnelIntegrationTest {

    private static final String PREFIX = "ycfun";
    private static final String PWD = "fun-2026";
    private static final String SLUG = "ycfun-drama";

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private AdminUserMapper adminUserMapper;
    @Autowired
    private JdbcTemplate jdbc;

    private String superToken;
    private String operatorToken;
    private long dramaId;
    private long[] episodeIds = new long[3];

    @BeforeEach
    void seed() {
        cleanAdminAccounts();
        insertAdmin(PREFIX + "root", AdminRole.SUPER_ADMIN);
        insertAdmin(PREFIX + "op", AdminRole.OPERATOR);
        superToken = token(PREFIX + "root");
        operatorToken = token(PREFIX + "op");
        seedDrama();

        // 1. 详情页：4 人（9001–9004）
        for (long uid = 9001L; uid <= 9004L; uid++) {
            insertEvent(uid, "detail_view", 0);
        }
        // 2. 播放：9001–9003（9004 只看详情没播）
        for (long uid = 9001L; uid <= 9003L; uid++) {
            insertPlay(uid, 1);
        }
        // 3. 看到付费墙：9001–9003
        for (long uid = 9001L; uid <= 9003L; uid++) {
            insertEvent(uid, "paywall_show", 2);
        }
        // 4. 点解锁：9001、9002（9003 看到墙但没点）
        insertEvent(9001L, "unlock_click", 2);
        insertEvent(9002L, "unlock_click", 2);
        // 5. 解锁成功：9001、9002
        insertUnlock(9001L, 2);
        insertUnlock(9002L, 2);
        // 6. 充值：9001 已支付，9002 未支付，9099 与本案无关
        insertOrder("ycfun-paid", 9001L, 1, true);
        insertOrder("ycfun-pending", 9002L, 0, false);
        insertOrder("ycfun-other", 9099L, 1, true);
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM app_event WHERE drama_id = ?", dramaId);
        jdbc.update("DELETE FROM play_log WHERE drama_id = ?", dramaId);
        jdbc.update("DELETE FROM unlock_record WHERE drama_id = ?", dramaId);
        jdbc.update("DELETE FROM recharge_order WHERE order_no LIKE 'ycfun-%'");
        jdbc.update("DELETE FROM episode WHERE drama_id = ?", dramaId);
        jdbc.update("DELETE FROM drama WHERE id = ?", dramaId);
        cleanAdminAccounts();
    }

    // ---------- 漏斗 ----------

    @Test
    @DisplayName("六步顺序固定，第一步转化率 1、无流失")
    void stepsShape() {
        JsonNode data = funnel(superToken, "?days=7");
        JsonNode steps = data.path("steps");
        assertThat(steps.size()).isEqualTo(6);

        String[] keys = {"detail_view", "play_start", "paywall_show", "unlock_click", "unlock_success",
                "recharge_paid"};
        for (int i = 0; i < keys.length; i++) {
            assertThat(steps.get(i).path("key").asText()).isEqualTo(keys[i]);
        }
        assertThat(steps.get(0).path("rate").asDouble()).isEqualTo(1.0);
        assertThat(steps.get(0).path("lost").asLong()).isZero();
        assertThat(data.path("days").asInt()).isEqualTo(7);
        assertThat(data.path("users").asLong()).isEqualTo(4);
        assertThat(data.path("approximate").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("严格交集：4 → 3 → 3 → 2 → 2 → 1")
    void strictIntersection() {
        JsonNode steps = funnel(superToken, "?days=7").path("steps");
        long[] expected = {4, 3, 3, 2, 2, 1};
        for (int i = 0; i < expected.length; i++) {
            assertThat(steps.get(i).path("users").asLong())
                    .as("第 %d 步", i + 1)
                    .isEqualTo(expected[i]);
        }
        long[] lost = {0, 1, 0, 1, 0, 1};
        for (int i = 0; i < lost.length; i++) {
            assertThat(steps.get(i).path("lost").asLong()).isEqualTo(lost[i]);
        }
    }

    @Test
    @DisplayName("每一步的转化率相对上一步，保留三位小数")
    void rates() {
        JsonNode steps = funnel(superToken, "?days=7").path("steps");
        assertThat(steps.get(1).path("rate").asDouble()).isEqualTo(0.75);
        assertThat(steps.get(2).path("rate").asDouble()).isEqualTo(1.0);
        assertThat(steps.get(3).path("rate").asDouble()).isEqualTo(0.667);
        assertThat(steps.get(4).path("rate").asDouble()).isEqualTo(1.0);
        assertThat(steps.get(5).path("rate").asDouble()).isEqualTo(0.5);
    }

    @Test
    @DisplayName("充值按「解锁过且区间内付过钱」算，不把别人的充值算进来")
    void rechargeNeedsUnlockAndOrder() {
        // 9099 只在别的场合付过钱，从未看过本剧
        JsonNode last = funnel(superToken, "?days=7").path("steps").get(5);
        assertThat(last.path("users").asLong()).isEqualTo(1);
    }

    @Test
    @DisplayName("整部剧没有埋点时六步全 0，不报错")
    void emptyDrama() {
        jdbc.update("DELETE FROM app_event WHERE drama_id = ?", dramaId);
        jdbc.update("DELETE FROM play_log WHERE drama_id = ?", dramaId);
        jdbc.update("DELETE FROM unlock_record WHERE drama_id = ?", dramaId);

        JsonNode data = funnel(superToken, "?days=7");
        assertThat(data.path("users").asLong()).isZero();
        for (JsonNode step : data.path("steps")) {
            assertThat(step.path("users").asLong()).isZero();
            assertThat(step.path("lost").asLong()).isZero();
        }
    }

    @Test
    @DisplayName("days 越界与剧不存在分别 400 与 404")
    void badRequest() {
        assertThat(get(superToken, url("?days=0")).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get(superToken, url("?days=31")).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get(superToken, "/api/v1/admin/dramas/99999999/funnel?days=7").getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("不带 token 401，运营角色可读")
    void access() {
        assertThat(get(null, url("?days=7")).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(funnel(operatorToken, "?days=7").path("steps").size()).isEqualTo(6);
    }

    // ---------- 上报接口 ----------

    @Test
    @DisplayName("未登录也能上报，落在 uid=0 且不进漏斗")
    void anonymousReport() {
        ResponseEntity<JsonNode> resp = post(null, Map.of("name", "detail_view", "dramaId", dramaId,
                "episodeNo", 1, "page", "detail"));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody().path("data").path("accepted").asBoolean()).isTrue();

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_event WHERE drama_id = ? AND uid = 0 AND name = 'detail_view'",
                Integer.class, dramaId);
        assertThat(count).isEqualTo(1);
    }

    @Test
    @DisplayName("不在白名单的事件名被拒，且不落库")
    void rejectUnknownName() {
        ResponseEntity<JsonNode> resp = post(null, Map.of("name", "page_view", "dramaId", dramaId));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_event WHERE drama_id = ? AND name = 'page_view'",
                Integer.class, dramaId);
        assertThat(count).isZero();
    }

    @Test
    @DisplayName("超长事件名与超长页面被校验拦下")
    void rejectTooLong() {
        assertThat(post(null, Map.of("name", "x".repeat(33))).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(post(null, Map.of("name", "detail_view", "page", "x".repeat(33))).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    // ---------- 工具 ----------

    private void seedDrama() {
        jdbc.update("""
                INSERT INTO drama (title, slug, total_episodes, status, published_at)
                VALUES (?, ?, 3, 1, NOW(3))
                """, "漏斗测试剧", SLUG);
        dramaId = jdbc.queryForObject("SELECT id FROM drama WHERE slug = ?", Long.class, SLUG);
        for (int no = 1; no <= 3; no++) {
            jdbc.update("""
                    INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status)
                    VALUES (?, ?, ?, 30, ?, ?, 1)
                    """, dramaId, no, "第 " + no + " 集", no == 1 ? 1 : 0, no == 1 ? 0L : 30L);
            episodeIds[no - 1] = jdbc.queryForObject(
                    "SELECT id FROM episode WHERE drama_id = ? AND no = ?", Long.class, dramaId, no);
        }
    }

    private void insertEvent(long uid, String name, int no) {
        jdbc.update("""
                INSERT INTO app_event (uid, name, drama_id, episode_no, page, created_at)
                VALUES (?, ?, ?, ?, 'play', NOW(3))
                """, uid, name, dramaId, no);
    }

    private void insertPlay(long uid, int no) {
        jdbc.update("""
                INSERT INTO play_log (uid, drama_id, episode_id, episode_no, started_at, last_at,
                                      max_position_sec, duration_sec, finished)
                VALUES (?, ?, ?, ?, NOW(3), NOW(3), 30, 30, 1)
                """, uid, dramaId, episodeIds[no - 1], no);
    }

    private void insertUnlock(long uid, int no) {
        jdbc.update("""
                INSERT INTO unlock_record (uid, drama_id, episode_id, episode_no, coin_price, created_at)
                VALUES (?, ?, ?, ?, 30, NOW(3))
                """, uid, dramaId, episodeIds[no - 1], no);
    }

    private void insertOrder(String orderNo, long uid, int status, boolean paid) {
        jdbc.update("""
                INSERT INTO recharge_order (order_no, uid, package_id, coins, amount_cents, channel,
                                            status, paid_at)
                VALUES (?, ?, 1, 60, 600, 'MOCK', ?, ?)
                """, orderNo, uid, status, paid ? java.sql.Timestamp.valueOf(java.time.LocalDateTime.now()) : null);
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

    private String url(String query) {
        return "/api/v1/admin/dramas/" + dramaId + "/funnel" + query;
    }

    private JsonNode funnel(String token, String query) {
        ResponseEntity<JsonNode> resp = get(token, url(query));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data");
    }

    private HttpHeaders json() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private ResponseEntity<JsonNode> get(String token, String path) {
        HttpHeaders headers = json();
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    private ResponseEntity<JsonNode> post(String token, Map<String, Object> body) {
        Map<String, Object> payload = new HashMap<>(body);
        HttpHeaders headers = json();
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return http.exchange("/api/v1/events", HttpMethod.POST, new HttpEntity<>(payload, headers),
                JsonNode.class);
    }
}