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

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P10-03 用户分群集成测试。
 *
 * 分群是全站累计聚合，不能为了测试清空演示数据，所以用「基线差量」：
 * 先取一次接口结果，再插 8 个测试用户（含 1 个已删除、1 个封禁），
 * 断言每个桶、每个群的人数增量与收入增量，而不是断言绝对值。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P10-03 付费用户分群")
class AdminSegmentIntegrationTest {

    private static final String PREFIX = "ycseg";
    private static final String PWD = "seg-2026";
    private static final String SLUG = "ycseg-drama";
    private static final long UID_BASE = 20001L;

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
    private JsonNode baseline;

    @BeforeEach
    void seed() {
        cleanAdminAccounts();
        insertAdmin(PREFIX + "root", AdminRole.SUPER_ADMIN);
        insertAdmin(PREFIX + "op", AdminRole.OPERATOR);
        superToken = token(PREFIX + "root");
        operatorToken = token(PREFIX + "op");

        clearFixture();
        seedDramaAndEpisode();
        baseline = segments(superToken);
        seedUsers();
    }

    @AfterEach
    void cleanup() {
        clearFixture();
        jdbc.update("DELETE FROM episode WHERE drama_id = ?", dramaId);
        jdbc.update("DELETE FROM drama WHERE id = ?", dramaId);
        cleanAdminAccounts();
    }

    // ---------- 用例 ----------

    @Test
    @DisplayName("档位：两个未付费 + 四档各一人，收入增量 205 元")
    void tiers() {
        JsonNode now = segments(superToken);

        assertThat(delta(now, "free")).isEqualTo(2);
        assertThat(delta(now, "t1")).isEqualTo(1);
        assertThat(delta(now, "t2")).isEqualTo(1);
        assertThat(delta(now, "t3")).isEqualTo(1);
        assertThat(delta(now, "t4")).isEqualTo(1);

        assertThat(now.path("summary").path("users").asLong()
                - baseline.path("summary").path("users").asLong()).isEqualTo(6);
        assertThat(now.path("summary").path("totalCents").asLong()
                - baseline.path("summary").path("totalCents").asLong()).isEqualTo(20500);
    }

    @Test
    @DisplayName("行为群：沉默 / 只看不付 / 充值未消费 / 轻度 2 人 / 重度 1 人")
    void behaviors() {
        JsonNode now = segments(superToken);

        assertThat(behaviorDelta(now, "silent")).isEqualTo(1);
        assertThat(behaviorDelta(now, "free_viewer")).isEqualTo(1);
        assertThat(behaviorDelta(now, "topup_idle")).isEqualTo(1);
        assertThat(behaviorDelta(now, "light_payer")).isEqualTo(2);
        assertThat(behaviorDelta(now, "heavy_payer")).isEqualTo(1);
    }

    @Test
    @DisplayName("已删除与封禁用户不进分母，也不影响收入")
    void excludeDeletedAndBanned() {
        // 20007 已删除、20008 封禁，各充了 100 元；若被算进来，t4 会多 2 人
        JsonNode now = segments(superToken);
        assertThat(delta(now, "t4")).isEqualTo(1);
        assertThat(now.path("summary").path("users").asLong()
                - baseline.path("summary").path("users").asLong()).isEqualTo(6);
    }

    @Test
    @DisplayName("付费率与 ARPPU 与人数、金额自洽")
    void summaryConsistent() {
        JsonNode now = segments(superToken);
        JsonNode s = now.path("summary");
        long users = s.path("users").asLong();
        long payers = s.path("payers").asLong();
        long total = s.path("totalCents").asLong();

        assertThat(payers - baseline.path("summary").path("payers").asLong()).isEqualTo(4);
        assertThat(s.path("payRate").asDouble()).isEqualTo(round3(payers, users));
        assertThat(s.path("arppuCents").asLong()).isEqualTo(payers == 0 ? 0 : Math.round((double) total / payers));
        assertThat(s.path("arpuCents").asLong()).isEqualTo(users == 0 ? 0 : Math.round((double) total / users));
        // 两个视角的分母必须一致：档位人数之和 = 行为群人数之和 = 注册用户数
        assertThat(sumOfUsers(now, "tiers")).isEqualTo(users);
        assertThat(sumOfUsers(now, "behaviors")).isEqualTo(users);
    }

    @Test
    @DisplayName("五段固定返回，缺段补 0 而不是消失")
    void fixedSections() {
        JsonNode now = segments(superToken);
        assertThat(now.path("tiers").size()).isEqualTo(5);
        assertThat(now.path("behaviors").size()).isEqualTo(5);
    }

    @Test
    @DisplayName("不带 token 401，运营角色可读")
    void access() {
        assertThat(get(null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(get(operatorToken).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    // ---------- 造数 ----------

    private void seedDramaAndEpisode() {
        jdbc.update("""
                INSERT INTO drama (title, slug, total_episodes, status, published_at)
                VALUES (?, ?, 3, 1, NOW(3))
                """, "分群测试剧", SLUG);
        dramaId = jdbc.queryForObject("SELECT id FROM drama WHERE slug = ?", Long.class, SLUG);
        // 一定要建 3 集：解锁集数是 COUNT(DISTINCT episode_id)，
        // 同一集解锁三次只算 1 集，那样「重度付费」就造不出来了
        for (int no = 1; no <= 3; no++) {
            jdbc.update("""
                    INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status)
                    VALUES (?, ?, ?, 30, 0, 30, 1)
                    """, dramaId, no, "第 " + no + " 集");
            episodeIds[no - 1] = jdbc.queryForObject(
                    "SELECT id FROM episode WHERE drama_id = ? AND no = ?", Long.class, dramaId, no);
        }
    }

    private void seedUsers() {
        // 20001 首充 5 元、解锁 1 集、看过 → 轻度
        insertUser(20001L, "13800020001", 1, 0);
        insertOrder("ycseg-1", 20001L, 500);
        insertUnlock(20001L, 1);
        insertPlay(20001L);

        // 20002 充 20 元、解锁 3 集 → 重度
        insertUser(20002L, "13800020002", 1, 0);
        insertOrder("ycseg-2", 20002L, 2000);
        insertUnlock(20002L, 1);
        insertUnlock(20002L, 2);
        insertUnlock(20002L, 3);

        // 20003 充 60 元、解锁 2 集、看过 → 轻度
        insertUser(20003L, "13800020003", 1, 0);
        insertOrder("ycseg-3", 20003L, 6000);
        insertUnlock(20003L, 1);
        insertUnlock(20003L, 2);
        insertPlay(20003L);

        // 20004 充 120 元、零解锁、没看过 → 充值未消费
        insertUser(20004L, "13800020004", 1, 0);
        insertOrder("ycseg-4", 20004L, 12000);

        // 20005 只看不付
        insertUser(20005L, "13800020005", 1, 0);
        insertPlay(20005L);

        // 20006 沉默
        insertUser(20006L, "13800020006", 1, 0);

        // 20007 已删除、20008 封禁，各充 100 元，都必须被排除
        insertUser(20007L, "13800020007", 1, 1);
        insertOrder("ycseg-7", 20007L, 10000);
        insertUser(20008L, "13800020008", 2, 0);
        insertOrder("ycseg-8", 20008L, 10000);
    }

    private void insertUser(long id, String phone, int status, int deleted) {
        jdbc.update("""
                INSERT INTO app_user (id, phone, nickname, status, deleted, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, NOW(3), NOW(3))
                """, id, phone, "分群用户" + id, status, deleted);
    }

    private void insertOrder(String orderNo, long uid, long cents) {
        jdbc.update("""
                INSERT INTO recharge_order (order_no, uid, package_id, coins, amount_cents, channel,
                                            status, created_at, paid_at)
                VALUES (?, ?, 1, 60, ?, 'MOCK', 1, NOW(3), ?)
                """, orderNo, uid, cents, Timestamp.valueOf(LocalDateTime.now()));
    }

    private void insertUnlock(long uid, int no) {
        jdbc.update("""
                INSERT INTO unlock_record (uid, drama_id, episode_id, episode_no, coin_price, created_at)
                VALUES (?, ?, ?, ?, 30, NOW(3))
                """, uid, dramaId, episodeIds[no - 1], no);
    }

    private void insertPlay(long uid) {
        jdbc.update("""
                INSERT INTO play_log (uid, drama_id, episode_id, episode_no, started_at, last_at,
                                      max_position_sec, duration_sec, finished)
                VALUES (?, ?, ?, 1, NOW(3), NOW(3), 30, 30, 1)
                """, uid, dramaId, episodeIds[0]);
    }

    private void clearFixture() {
        jdbc.update("DELETE FROM play_log WHERE uid BETWEEN 20001 AND 20099");
        jdbc.update("DELETE FROM unlock_record WHERE uid BETWEEN 20001 AND 20099");
        jdbc.update("DELETE FROM recharge_order WHERE order_no LIKE 'ycseg-%'");
        jdbc.update("DELETE FROM app_user WHERE id BETWEEN 20001 AND 20099");
    }

    // ---------- 断言工具 ----------

    private long delta(JsonNode now, String key) {
        return usersOf(now, "tiers", key) - usersOf(baseline, "tiers", key);
    }

    private long behaviorDelta(JsonNode now, String key) {
        return usersOf(now, "behaviors", key) - usersOf(baseline, "behaviors", key);
    }

    private static long usersOf(JsonNode data, String array, String key) {
        for (JsonNode row : data.path(array)) {
            if (key.equals(row.path("key").asText())) {
                return row.path("users").asLong();
            }
        }
        return 0L;
    }

    private static long sumOfUsers(JsonNode data, String array) {
        long sum = 0L;
        for (JsonNode row : data.path(array)) {
            sum += row.path("users").asLong();
        }
        return sum;
    }

    private static double round3(long numerator, long denominator) {
        if (denominator <= 0) {
            return 0d;
        }
        return Math.round(numerator * 1000.0 / denominator) / 1000.0;
    }

    // ---------- 请求 ----------

    private JsonNode segments(String token) {
        ResponseEntity<JsonNode> resp = get(token);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data");
    }

    private ResponseEntity<JsonNode> get(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return http.exchange("/api/v1/admin/users/segments", HttpMethod.GET,
                new HttpEntity<>(headers), JsonNode.class);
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
        Map<String, String> body = new LinkedHashMap<>();
        body.put("username", username);
        body.put("password", PWD);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<JsonNode> resp = http.exchange("/api/v1/admin/auth/login", HttpMethod.POST,
                new HttpEntity<>(body, headers), JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data").path("token").asText();
    }
}