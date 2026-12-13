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
 * P12-01 分群时间维度集成测试。
 *
 * 分群是实时聚合，不能清空演示数据，所以沿用 P10-03 的「基线差量」：先按三种口径各取一次
 * baseline（30 天 / 7 天 / 累计），再插入 9 个时间分布刻意错开的用户，断言增量。
 *
 * 造数的时间轴（相对今天）：
 * <ul>
 *   <li>21001 注册 3 天，充 30 元 → 近 30 天是 t2，近 7 天也在窗口内</li>
 *   <li>21002 注册 5 天，充 5 元 + 解锁 1 集 → 轻度付费</li>
 *   <li>21003 注册 2 天，零动作 → 窗口口径下的沉默</li>
 *   <li>21004 注册 90 天，10 天前充 5 元 → 进 30 天窗口，但不进 7 天，也不算新增注册</li>
 *   <li>21005 注册 100 天，45 天前充 5 元，近 7 天只播放 → 近 7 天是只看不付，累计仍是付费</li>
 *   <li>21006 注册 60 天，40 天前充 100 元，近 7 天又充 5 元 → 近 7 天不是首充</li>
 *   <li>21007 注册 200 天，零动作 → 只出现在累计口径，窗口口径必须排除</li>
 *   <li>21010 注册 20 天，没充没看，10 天前用旧余额解锁 1 集 → 轻度付费，不能算沉默</li>
 *   <li>21008 / 21009 已删除 / 封禁，任何口径都不许进</li>
 * </ul>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P12-01 分群时间维度")
class AdminSegmentWindowIntegrationTest {

    private static final String PREFIX = "ycwin";
    private static final String PWD = "win-2026";
    private static final String SLUG = "ycwin-drama";

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private AdminUserMapper adminUserMapper;
    @Autowired
    private JdbcTemplate jdbc;

    private String superToken;
    private String operatorToken;
    private long dramaId;
    private long episodeId;
    private JsonNode baseline30;
    private JsonNode baseline7;
    private JsonNode baseline0;

    @BeforeEach
    void seed() {
        cleanAdminAccounts();
        insertAdmin(PREFIX + "root", AdminRole.SUPER_ADMIN);
        insertAdmin(PREFIX + "op", AdminRole.OPERATOR);
        superToken = token(PREFIX + "root");
        operatorToken = token(PREFIX + "op");

        clearFixture();
        seedDramaAndEpisode();
        baseline30 = segments(superToken, 30);
        baseline7 = segments(superToken, 7);
        baseline0 = segments(superToken, null);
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
    @DisplayName("近 30 天：分母只算窗口内用户，新增注册与首充单算")
    void thirtyDays() {
        JsonNode now = segments(superToken, 30);

        assertThat(now.path("summary").path("windowDays").asLong()).isEqualTo(30);
        assertThat(summaryDelta(baseline30, now, "users")).isEqualTo(7);

        assertThat(tierDelta(baseline30, now, "free")).isEqualTo(3); // 21003 只注册 + 21005 只播放 + 21010 旧余额解锁
        assertThat(tierDelta(baseline30, now, "t1")).isEqualTo(3);   // 21002 / 21004 / 21006 各 5 元
        assertThat(tierDelta(baseline30, now, "t2")).isEqualTo(1);   // 21001 30 元
        assertThat(tierDelta(baseline30, now, "t3")).isZero();
        assertThat(tierDelta(baseline30, now, "t4")).isZero();

        // 新增注册：21001 / 21002 / 21003 / 21010；21004 注册在 90 天前
        assertThat(summaryDelta(baseline30, now, "newUsers")).isEqualTo(4);
        // 首充：21001 / 21002 / 21004；21005、21006 的首单都在 30 天前，复购不算新增付费
        assertThat(summaryDelta(baseline30, now, "firstPayers")).isEqualTo(3);

        assertThat(behaviorDelta(baseline30, now, "silent")).isEqualTo(1);
        assertThat(behaviorDelta(baseline30, now, "free_viewer")).isEqualTo(1);
        assertThat(behaviorDelta(baseline30, now, "topup_idle")).isEqualTo(3);
        assertThat(behaviorDelta(baseline30, now, "light_payer")).isEqualTo(2);
        assertThat(behaviorDelta(baseline30, now, "heavy_payer")).isZero();
    }

    @Test
    @DisplayName("近 7 天：10 天前的充值被排除，45 天前的付费用户回落成只看不付")
    void sevenDays() {
        JsonNode now = segments(superToken, 7);

        assertThat(now.path("summary").path("windowDays").asLong()).isEqualTo(7);
        assertThat(summaryDelta(baseline7, now, "users")).isEqualTo(5);

        assertThat(tierDelta(baseline7, now, "free")).isEqualTo(2); // 21003 只注册 + 21005 只播放
        assertThat(tierDelta(baseline7, now, "t1")).isEqualTo(2);   // 21002 / 21006
        assertThat(tierDelta(baseline7, now, "t2")).isEqualTo(1);   // 21001

        assertThat(summaryDelta(baseline7, now, "newUsers")).isEqualTo(3);
        assertThat(summaryDelta(baseline7, now, "firstPayers")).isEqualTo(2); // 21006 是复购

        assertThat(behaviorDelta(baseline7, now, "silent")).isEqualTo(1);
        assertThat(behaviorDelta(baseline7, now, "free_viewer")).isEqualTo(1);  // 21005 窗口内只有播放
        assertThat(behaviorDelta(baseline7, now, "topup_idle")).isEqualTo(2);   // 21001 / 21006
        assertThat(behaviorDelta(baseline7, now, "light_payer")).isEqualTo(1);
    }

    @Test
    @DisplayName("累计口径：缺省与 days=0 等价，历史沉默用户仍进分母")
    void cumulative() {
        JsonNode omitted = segments(superToken, null);
        JsonNode zero = segments(superToken, 0);

        assertThat(zero.path("summary").path("windowDays").asLong()).isZero();
        assertThat(zero.path("summary").path("users").asLong())
                .isEqualTo(omitted.path("summary").path("users").asLong());
        assertThat(zero.path("summary").path("payers").asLong())
                .isEqualTo(omitted.path("summary").path("payers").asLong());

        // 21001–21007 + 21010 八个正常用户都进累计分母；21008 已删、21009 封禁不算
        assertThat(summaryDelta(baseline0, zero, "users")).isEqualTo(8);
        // 累计口径下「新增」取全量（D-08），不是 0
        assertThat(summaryDelta(baseline0, zero, "newUsers")).isEqualTo(8);
        assertThat(summaryDelta(baseline0, zero, "firstPayers")).isEqualTo(5);
        assertThat(tierDelta(baseline0, zero, "free")).isEqualTo(3); // 21003 / 21007 / 21010
    }

    @Test
    @DisplayName("days 越界 400，0 与不传参都合法")
    void validation() {
        assertThat(get(366, superToken).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get(-1, superToken).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get(0, superToken).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get(365, superToken).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("不带 token 401，运营角色可读")
    void access() {
        assertThat(get(30, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(get(30, operatorToken).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    // ---------- 造数 ----------

    private void seedDramaAndEpisode() {
        jdbc.update("""
                INSERT INTO drama (title, slug, total_episodes, status, published_at)
                VALUES (?, ?, 1, 1, NOW(3))
                """, "窗口测试剧", SLUG);
        dramaId = jdbc.queryForObject("SELECT id FROM drama WHERE slug = ?", Long.class, SLUG);
        jdbc.update("""
                INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status)
                VALUES (?, 1, '第 1 集', 30, 0, 30, 1)
                """, dramaId);
        episodeId = jdbc.queryForObject(
                "SELECT id FROM episode WHERE drama_id = ? AND no = 1", Long.class, dramaId);
    }

    private void seedUsers() {
        // 21001 注册 3 天，窗口内充 30 元，没解锁 → t2 / 充值未消费
        insertUser(21001L, "13800021001", 1, 0, 3);
        insertOrder("ycwin-1", 21001L, 3000, 3);

        // 21002 注册 5 天，充 5 元 + 解锁 1 集 → t1 / 轻度
        insertUser(21002L, "13800021002", 1, 0, 5);
        insertOrder("ycwin-2", 21002L, 500, 5);
        insertUnlock(21002L, 5);

        // 21003 注册 2 天，零动作 → 窗口口径下的沉默
        insertUser(21003L, "13800021003", 1, 0, 2);

        // 21004 注册 90 天，10 天前充 5 元 → 30 天窗口内，7 天窗口外
        insertUser(21004L, "13800021004", 1, 0, 90);
        insertOrder("ycwin-4", 21004L, 500, 10);

        // 21005 注册 100 天，45 天前充 5 元，近 7 天只播放
        insertUser(21005L, "13800021005", 1, 0, 100);
        insertOrder("ycwin-5", 21005L, 500, 45);
        insertPlay(21005L, 3);

        // 21006 注册 60 天，40 天前充 100 元，近 7 天又充 5 元 → 复购，不算首充
        insertUser(21006L, "13800021006", 1, 0, 60);
        insertOrder("ycwin-6a", 21006L, 10000, 40);
        insertOrder("ycwin-6b", 21006L, 500, 2);

        // 21007 注册 200 天，零动作 → 只在累计口径出现
        insertUser(21007L, "13800021007", 1, 0, 200);

        // 21010 注册 20 天，没充没看，10 天前用旧余额解锁 1 集
        // → 必须算轻度付费，不能算沉默（沉默群的「人均解锁」只能是 0）
        insertUser(21010L, "13800021010", 1, 0, 20);
        insertUnlock(21010L, 10);

        // 21008 已删除、21009 封禁，任何口径都不许进
        insertUser(21008L, "13800021008", 1, 1, 1);
        insertOrder("ycwin-8", 21008L, 10000, 1);
        insertUser(21009L, "13800021009", 2, 0, 1);
        insertOrder("ycwin-9", 21009L, 10000, 1);
    }

    private void insertUser(long id, String phone, int status, int deleted, int createdDaysAgo) {
        jdbc.update("""
                INSERT INTO app_user (id, phone, nickname, status, deleted, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, phone, "窗口用户" + id, status, deleted,
                daysAgo(createdDaysAgo), daysAgo(createdDaysAgo));
    }

    private void insertOrder(String orderNo, long uid, long cents, int paidDaysAgo) {
        jdbc.update("""
                INSERT INTO recharge_order (order_no, uid, package_id, coins, amount_cents, channel,
                                            status, created_at, paid_at)
                VALUES (?, ?, 1, 60, ?, 'MOCK', 1, ?, ?)
                """, orderNo, uid, cents, daysAgo(paidDaysAgo), daysAgo(paidDaysAgo));
    }

    private void insertUnlock(long uid, int unlockedDaysAgo) {
        jdbc.update("""
                INSERT INTO unlock_record (uid, drama_id, episode_id, episode_no, coin_price, created_at)
                VALUES (?, ?, ?, 1, 30, ?)
                """, uid, dramaId, episodeId, daysAgo(unlockedDaysAgo));
    }

    private void insertPlay(long uid, int playedDaysAgo) {
        jdbc.update("""
                INSERT INTO play_log (uid, drama_id, episode_id, episode_no, started_at, last_at,
                                      max_position_sec, duration_sec, finished)
                VALUES (?, ?, ?, 1, ?, ?, 30, 30, 1)
                """, uid, dramaId, episodeId, daysAgo(playedDaysAgo), daysAgo(playedDaysAgo));
    }

    private static Timestamp daysAgo(int days) {
        return Timestamp.valueOf(LocalDateTime.now().minusDays(days));
    }

    private void clearFixture() {
        jdbc.update("DELETE FROM play_log WHERE uid BETWEEN 21001 AND 21099");
        jdbc.update("DELETE FROM unlock_record WHERE uid BETWEEN 21001 AND 21099");
        jdbc.update("DELETE FROM recharge_order WHERE order_no LIKE 'ycwin-%'");
        jdbc.update("DELETE FROM app_user WHERE id BETWEEN 21001 AND 21099");
    }

    // ---------- 断言工具 ----------

    private static long summaryDelta(JsonNode baseline, JsonNode now, String field) {
        return now.path("summary").path(field).asLong() - baseline.path("summary").path(field).asLong();
    }

    private static long tierDelta(JsonNode baseline, JsonNode now, String key) {
        return usersOf(now, "tiers", key) - usersOf(baseline, "tiers", key);
    }

    private static long behaviorDelta(JsonNode baseline, JsonNode now, String key) {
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

    // ---------- 请求 ----------

    private JsonNode segments(String token, Integer days) {
        ResponseEntity<JsonNode> resp = get(days, token);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data");
    }

    private ResponseEntity<JsonNode> get(Integer days, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        String url = days == null
                ? "/api/v1/admin/users/segments"
                : "/api/v1/admin/users/segments?days=" + days;
        return http.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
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