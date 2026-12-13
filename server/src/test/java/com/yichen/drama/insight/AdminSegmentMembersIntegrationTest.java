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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P12-02 分群下钻集成测试。
 *
 * 与 P12-01 同样的「基线差量」思路，但这里要守住的核心不变量只有一条：
 * 名单接口的 total 必须等于分群页同一群的人数。造数用 22001–22005 五个用户，
 * 分别覆盖充值未消费、重度、沉默、只看不付、已删除五种情况。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P12-02 分群下钻")
class AdminSegmentMembersIntegrationTest {

    private static final String PREFIX = "ycmem";
    private static final String PWD = "mem-2026";
    private static final String SLUG = "ycmem-drama";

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

    @BeforeEach
    void seed() {
        cleanAdminAccounts();
        insertAdmin(PREFIX + "root", AdminRole.SUPER_ADMIN);
        insertAdmin(PREFIX + "op", AdminRole.OPERATOR);
        superToken = token(PREFIX + "root");
        operatorToken = token(PREFIX + "op");

        clearFixture();
        seedDramaAndEpisode();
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
    @DisplayName("名单人数与分群那一行一致，且只包含这一群的人")
    void totalMatchesSegment() {
        JsonNode segments = segments(superToken, 30);
        long expected = usersOf(segments, "behaviors", "topup_idle");

        JsonNode page = membersData("topup_idle", 30, 1, 100, superToken);
        assertThat(page.path("total").asLong()).isEqualTo(expected);

        List<Long> fixtureUids = fixtureUids(allMembers("topup_idle", 30, superToken));
        assertThat(fixtureUids).containsExactly(22001L);
    }

    @Test
    @DisplayName("列表只给脱敏号，明文不出现在名单里")
    void maskedOnly() {
        JsonNode page = membersData("topup_idle", 30, 1, 100, superToken);
        JsonNode row = find(page.path("list"), 22001L);
        assertThat(row).isNotNull();
        assertThat(row.path("phoneMasked").asText()).isEqualTo("138****2001");
        assertThat(page.toString()).doesNotContain("13800022001");
    }

    @Test
    @DisplayName("按窗口内充值降序，翻页不重复")
    void sortedAndPaged() {
        List<JsonNode> all = allMembers("heavy_payer", 30, superToken);
        long previous = Long.MAX_VALUE;
        for (JsonNode row : all) {
            long cents = row.path("windowCents").asLong();
            assertThat(cents).isLessThanOrEqualTo(previous);
            previous = cents;
        }

        JsonNode first = membersData("free", 30, 1, 2, superToken);
        JsonNode second = membersData("free", 30, 2, 2, superToken);
        List<Long> firstUids = uids(first.path("list"));
        List<Long> secondUids = uids(second.path("list"));
        // 用交集判断重复：第二页可能是空页，AssertJ 的 doesNotContainAnyElementsOf 不收空参数
        List<Long> overlap = new ArrayList<>(firstUids);
        overlap.retainAll(secondUids);
        assertThat(overlap).isEmpty();
        assertThat(first.path("total").asLong()).isEqualTo(second.path("total").asLong());
    }

    @Test
    @DisplayName("累计口径：沉默群只剩零动作的人，已删用户不出现")
    void cumulative() {
        List<Long> uids = fixtureUids(allMembers("silent", 0, superToken));
        assertThat(uids).containsExactly(22003L);

        JsonNode segments = segments(superToken, null);
        JsonNode page = membersData("silent", null, 1, 100, superToken);
        assertThat(page.path("total").asLong())
                .isEqualTo(usersOf(segments, "behaviors", "silent"));
    }

    @Test
    @DisplayName("参数校验：未知分群 / size 越界 / days 越界 400，page=0 按 1 处理")
    void validation() {
        assertThat(get("/api/v1/admin/users/segments/members?segment=vip", superToken).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get("/api/v1/admin/users/segments/members?segment=free&size=101", superToken).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get("/api/v1/admin/users/segments/members?segment=free&days=366", superToken).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        JsonNode zeroPage = membersData("free", 30, 0, 20, superToken);
        assertThat(zeroPage.path("page").asInt()).isEqualTo(1);
    }

    @Test
    @DisplayName("完整手机号：超管可取且落审计，运营 403，不存在 404")
    void revealPhone() {
        ResponseEntity<JsonNode> ok = get("/api/v1/admin/users/22001/phone", superToken);
        assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ok.getBody().path("data").path("phone").asText()).isEqualTo("13800022001");

        Integer audits = jdbc.queryForObject("""
                SELECT COUNT(*) FROM admin_audit_log
                WHERE action = 'USER_PHONE_VIEW' AND target_id = '22001'
                """, Integer.class);
        assertThat(audits).isEqualTo(1);
        String detail = jdbc.queryForObject("""
                SELECT detail FROM admin_audit_log
                WHERE action = 'USER_PHONE_VIEW' AND target_id = '22001'
                ORDER BY id DESC LIMIT 1
                """, String.class);
        assertThat(detail).isEqualTo("138****2001");

        assertThat(get("/api/v1/admin/users/22001/phone", operatorToken).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(get("/api/v1/admin/users/29999/phone", superToken).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("不带 token 401，运营可读名单")
    void access() {
        assertThat(get("/api/v1/admin/users/segments/members?segment=free", null).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(get("/api/v1/admin/users/segments/members?segment=free", operatorToken).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    // ---------- 造数 ----------

    private void seedDramaAndEpisode() {
        jdbc.update("""
                INSERT INTO drama (title, slug, total_episodes, status, published_at)
                VALUES (?, ?, 1, 1, NOW(3))
                """, "下钻测试剧", SLUG);
        dramaId = jdbc.queryForObject("SELECT id FROM drama WHERE slug = ?", Long.class, SLUG);
        jdbc.update("""
                INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status)
                VALUES (?, 1, '第 1 集', 30, 0, 30, 1)
                """, dramaId);
        episodeId = jdbc.queryForObject(
                "SELECT id FROM episode WHERE drama_id = ? AND no = 1", Long.class, dramaId);
    }

    private void seedUsers() {
        // 22001 注册 3 天，充 30 元，没解锁 → t2 / 充值未消费
        insertUser(22001L, "13800022001", 1, 0, 3);
        insertOrder("ycmem-1", 22001L, 3000, 3);

        // 22002 注册 3 天，充 5 元，解锁 3 集 → t1 / 重度
        insertUser(22002L, "13800022002", 1, 0, 3);
        insertOrder("ycmem-2", 22002L, 500, 3);
        for (int i = 2; i <= 4; i++) {
            insertUnlock(22002L, i, 3);
        }

        // 22003 注册 2 天，零动作 → 沉默
        insertUser(22003L, "13800022003", 1, 0, 2);

        // 22004 注册 100 天，45 天前充 5 元，近 7 天只播放 → 30 天窗口只看不付
        insertUser(22004L, "13800022004", 1, 0, 100);
        insertOrder("ycmem-4", 22004L, 500, 45);
        insertPlay(22004L, 3);

        // 22005 已删除，任何口径都不许出现
        insertUser(22005L, "13800022005", 1, 1, 200);
        insertOrder("ycmem-5", 22005L, 10000, 200);
    }

    private void insertUser(long id, String phone, int status, int deleted, int createdDaysAgo) {
        jdbc.update("""
                INSERT INTO app_user (id, phone, nickname, status, deleted, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, phone, "下钻用户" + id, status, deleted,
                daysAgo(createdDaysAgo), daysAgo(createdDaysAgo));
    }

    private void insertOrder(String orderNo, long uid, long cents, int paidDaysAgo) {
        jdbc.update("""
                INSERT INTO recharge_order (order_no, uid, package_id, coins, amount_cents, channel,
                                            status, created_at, paid_at)
                VALUES (?, ?, 1, 60, ?, 'MOCK', 1, ?, ?)
                """, orderNo, uid, cents, daysAgo(paidDaysAgo), daysAgo(paidDaysAgo));
    }

    /** 同一用户解锁三个不同集号，COUNT(DISTINCT episode_id) 才会是 3。 */
    private void insertUnlock(long uid, int no, int unlockedDaysAgo) {
        jdbc.update("""
                INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status)
                VALUES (?, ?, ?, 30, 0, 30, 1)
                """, dramaId, no, "第 " + no + " 集");
        Long id = jdbc.queryForObject(
                "SELECT id FROM episode WHERE drama_id = ? AND no = ?", Long.class, dramaId, no);
        jdbc.update("""
                INSERT INTO unlock_record (uid, drama_id, episode_id, episode_no, coin_price, created_at)
                VALUES (?, ?, ?, ?, 30, ?)
                """, uid, dramaId, id, no, daysAgo(unlockedDaysAgo));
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
        jdbc.update("DELETE FROM play_log WHERE uid BETWEEN 22001 AND 22099");
        jdbc.update("DELETE FROM unlock_record WHERE uid BETWEEN 22001 AND 22099");
        jdbc.update("DELETE FROM recharge_order WHERE order_no LIKE 'ycmem-%'");
        jdbc.update("DELETE FROM app_user WHERE id BETWEEN 22001 AND 22099");
        jdbc.update("DELETE FROM admin_audit_log WHERE target_type = 'APP_USER' AND target_id LIKE '22%'");
    }

    // ---------- 断言工具 ----------

    private static List<Long> uids(JsonNode list) {
        List<Long> result = new ArrayList<>();
        for (JsonNode row : list) {
            result.add(row.path("uid").asLong());
        }
        return result;
    }

    private static List<Long> fixtureUids(List<JsonNode> rows) {
        List<Long> result = new ArrayList<>();
        for (JsonNode row : rows) {
            long uid = row.path("uid").asLong();
            if (uid >= 22001 && uid <= 22099) {
                result.add(uid);
            }
        }
        return result;
    }

    private static JsonNode find(JsonNode list, long uid) {
        for (JsonNode row : list) {
            if (row.path("uid").asLong() == uid) {
                return row;
            }
        }
        return null;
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

    private List<JsonNode> allMembers(String segment, Integer days, String token) {
        List<JsonNode> all = new ArrayList<>();
        int page = 1;
        while (page <= 50) {
            JsonNode data = membersData(segment, days, page, 100, token);
            for (JsonNode row : data.path("list")) {
                all.add(row);
            }
            if (all.size() >= data.path("total").asLong()) {
                break;
            }
            page++;
        }
        return all;
    }

    private JsonNode membersData(String segment, Integer days, int page, int size, String token) {
        StringBuilder url = new StringBuilder("/api/v1/admin/users/segments/members?segment=")
                .append(segment).append("&page=").append(page).append("&size=").append(size);
        if (days != null) {
            url.append("&days=").append(days);
        }
        ResponseEntity<JsonNode> resp = get(url.toString(), token);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data");
    }

    private JsonNode segments(String token, Integer days) {
        String url = days == null
                ? "/api/v1/admin/users/segments"
                : "/api/v1/admin/users/segments?days=" + days;
        ResponseEntity<JsonNode> resp = get(url, token);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data");
    }

    private ResponseEntity<JsonNode> get(String url, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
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