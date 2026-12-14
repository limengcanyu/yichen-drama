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

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * P16-02 专题效果集成测试。
 *
 * 数据是按「次数与人数不是一个数」设计的，用来验证两套口径没串：
 * 曝光 4 次（其中 1 次匿名）来自 3 个人；进入 2 次 2 人；点剧 3 次 2 人（101 点了两次 A）；
 * 播放只挂在业务表上：101、103 看了 A，102 看了 B。
 *
 * 期望：曝光→进入 = 2/3，进入→点剧 = 2/2，点剧→播放 = 2/2（102 点了 A 但看的是 B，
 * 101 点了 A 也看了 A，所以整体交集 2 人）；单剧 A 是 1/2 = 0.5，B 没被点过，比率 0。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P16-02 专题效果")
class CollectionInsightIntegrationTest {

    private static final String PREFIX = "ycinsp";
    private static final String PWD = "insp-2026";
    /** 显式 ID：不抢自增，不碰演示数据里的 94xx / 93xx。 */
    private static final long COLLECTION_ID = 999_402L;
    private static final long DRAFT_ID = 999_403L;
    private static final long DRAMA_A = 999_321L;
    private static final long DRAMA_B = 999_322L;

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private AdminUserMapper adminUserMapper;
    @Autowired
    private JdbcTemplate jdbc;

    private String token;

    @BeforeEach
    void seed() {
        clean();
        insertAdmin();
        token = login();

        insertCollection(COLLECTION_ID, "洞察测试专题", 0);
        insertCollection(DRAFT_ID, "洞察测试草稿", 1);
        insertDrama(DRAMA_A, "ycinsp-a", "洞察测试剧 A");
        insertDrama(DRAMA_B, "ycinsp-b", "洞察测试剧 B");
        jdbc.update("INSERT INTO collection_item (collection_id, drama_id, sort) VALUES (?, ?, 10)", COLLECTION_ID, DRAMA_A);
        jdbc.update("INSERT INTO collection_item (collection_id, drama_id, sort) VALUES (?, ?, 20)", COLLECTION_ID, DRAMA_B);

        // 曝光：3 个登录用户 + 1 条匿名
        event(101L, "collection_show", 0, "home");
        event(102L, "collection_show", 0, "home");
        event(103L, "collection_show", 0, "theater");
        event(0L, "collection_show", 0, "home");
        // 进入：101、102
        event(101L, "collection_view", 0, "collection");
        event(102L, "collection_view", 0, "collection");
        // 点剧：101 点了两次 A，102 点了一次 A
        event(101L, "collection_click", DRAMA_A, "collection");
        event(101L, "collection_click", DRAMA_A, "collection");
        event(102L, "collection_click", DRAMA_A, "collection");
        // 播放：101、103 看 A；102 看 B
        play(101L, DRAMA_A);
        play(103L, DRAMA_A);
        play(102L, DRAMA_B);
    }

    @AfterEach
    void cleanup() {
        clean();
    }

    @Test
    @DisplayName("四段数与两个口径：次数含匿名，人数只算登录")
    void summaryKeepsCountAndUsersApart() {
        JsonNode summary = insight(COLLECTION_ID, "?days=7").path("summary");

        assertThat(summary.path("shows").asLong()).isEqualTo(4);
        assertThat(summary.path("showUsers").asLong()).isEqualTo(3);
        assertThat(summary.path("views").asLong()).isEqualTo(2);
        assertThat(summary.path("viewUsers").asLong()).isEqualTo(2);
        assertThat(summary.path("clicks").asLong()).isEqualTo(3);
        assertThat(summary.path("clickUsers").asLong()).isEqualTo(2);
        // 交集：点过 {101,102} ∩ 看过 {101,102,103} = 2，不是全体播放的 3
        assertThat(summary.path("playUsers").asLong()).isEqualTo(2);

        assertThat(summary.path("showToView").asDouble()).isCloseTo(0.667, within(0.001));
        assertThat(summary.path("viewToClick").asDouble()).isCloseTo(1.0, within(0.001));
        assertThat(summary.path("clickToPlay").asDouble()).isCloseTo(1.0, within(0.001));
    }

    @Test
    @DisplayName("成员按专题顺序，单剧交集单独算")
    void membersUsePerDramaIntersection() {
        JsonNode members = insight(COLLECTION_ID, "?days=7").path("members");

        assertThat(members.size()).isEqualTo(2);
        JsonNode a = members.get(0);
        assertThat(a.path("dramaId").asLong()).isEqualTo(DRAMA_A);
        assertThat(a.path("title").asText()).isEqualTo("洞察测试剧 A");
        assertThat(a.path("clicks").asLong()).isEqualTo(3);
        assertThat(a.path("clickUsers").asLong()).isEqualTo(2);
        assertThat(a.path("playedUsers").asLong()).isEqualTo(1);
        // 101 既点了 A 也看了 A，102 点了 A 但看的是 B
        assertThat(a.path("clickToPlay").asDouble()).isCloseTo(0.5, within(0.001));

        JsonNode b = members.get(1);
        assertThat(b.path("dramaId").asLong()).isEqualTo(DRAMA_B);
        assertThat(b.path("clicks").asLong()).isZero();
        assertThat(b.path("playedUsers").asLong()).isZero();
        assertThat(b.path("clickToPlay").asDouble()).isZero();
    }

    @Test
    @DisplayName("按天补洞：7 天一条不少，没数据的那天是 0")
    void dailyIsContinuous() {
        JsonNode daily = insight(COLLECTION_ID, "?days=7").path("daily");

        assertThat(daily.size()).isEqualTo(7);
        JsonNode today = daily.get(6);
        assertThat(today.path("shows").asLong()).isEqualTo(4);
        assertThat(today.path("views").asLong()).isEqualTo(2);
        assertThat(today.path("clicks").asLong()).isEqualTo(3);

        assertThat(daily.get(0).path("shows").asLong()).isZero();
    }

    @Test
    @DisplayName("一览表：含草稿，按进入次数倒序，草稿的数全 0")
    void overviewCoversAllCollections() {
        ResponseEntity<JsonNode> resp = get("/api/v1/admin/collections/insight?days=7");
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode data = resp.getBody().path("data");

        JsonNode mine = null;
        JsonNode draft = null;
        for (JsonNode row : data) {
            long id = row.path("id").asLong();
            if (id == COLLECTION_ID) {
                mine = row;
            }
            if (id == DRAFT_ID) {
                draft = row;
            }
        }
        assertThat(mine).isNotNull();
        assertThat(mine.path("memberCount").asInt()).isEqualTo(2);
        assertThat(mine.path("shows").asLong()).isEqualTo(4);
        assertThat(mine.path("views").asLong()).isEqualTo(2);
        assertThat(mine.path("clicks").asLong()).isEqualTo(3);
        assertThat(mine.path("users").asLong()).isEqualTo(3);

        assertThat(draft).isNotNull();
        assertThat(draft.path("views").asLong()).isZero();
        assertThat(draft.path("viewToClick").asDouble()).isZero();
        // 有数据的排在没数据的前面
        assertThat(data.get(0).path("id").asLong()).isEqualTo(COLLECTION_ID);
    }

    @Test
    @DisplayName("不存在的专题 404，days 越界 400，不带令牌 401")
    void guards() {
        ResponseEntity<JsonNode> missing = get("/api/v1/admin/collections/999499/insight?days=7");
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missing.getBody()).isNotNull();
        assertThat(missing.getBody().get("code").asInt()).isEqualTo(30006);

        assertThat(get("/api/v1/admin/collections/" + COLLECTION_ID + "/insight?days=31").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<JsonNode> anonymous = http.getForEntity(
                "/api/v1/admin/collections/" + COLLECTION_ID + "/insight", JsonNode.class);
        assertThat(anonymous.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    // ---------- 工具 ----------

    private JsonNode insight(long collectionId, String query) {
        ResponseEntity<JsonNode> resp = get("/api/v1/admin/collections/" + collectionId + "/insight" + query);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data");
    }

    private ResponseEntity<JsonNode> get(String path) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    private void event(long uid, String name, long dramaId, String page) {
        jdbc.update("""
                INSERT INTO app_event (uid, name, drama_id, collection_id, page, created_at)
                VALUES (?, ?, ?, ?, ?, NOW(3))
                """, uid, name, dramaId, COLLECTION_ID, page);
    }

    private void play(long uid, long dramaId) {
        LocalDateTime now = LocalDateTime.now();
        jdbc.update("""
                INSERT INTO play_log (uid, drama_id, episode_id, episode_no, started_at, last_at,
                                      max_position_sec, duration_sec, finished)
                VALUES (?, ?, ?, 1, ?, ?, 30, 30, 1)
                """, uid, dramaId, dramaId * 100 + 1, now, now);
    }

    private void insertCollection(long id, String name, int status) {
        jdbc.update("""
                INSERT INTO collection (id, name, summary, sort, status) VALUES (?, ?, '', 99, ?)
                """, id, name, status);
    }

    private void insertDrama(long id, String slug, String title) {
        jdbc.update("""
                INSERT INTO drama (id, title, slug, total_episodes, status, published_at)
                VALUES (?, ?, ?, 1, 1, NOW(3))
                """, id, title, slug);
    }

    private void insertAdmin() {
        AdminUserEntity admin = new AdminUserEntity();
        admin.setUsername(PREFIX + "root");
        admin.setPasswordHash(PasswordHasher.hash(PWD));
        admin.setDisplayName(PREFIX + "root");
        admin.setRole(AdminRole.SUPER_ADMIN.name());
        admin.setStatus(1);
        adminUserMapper.insert(admin);
    }

    private String login() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<JsonNode> resp = http.exchange("/api/v1/admin/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("username", PREFIX + "root", "password", PWD), headers), JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data").path("token").asText();
    }

    private void clean() {
        jdbc.update("DELETE FROM app_event WHERE collection_id IN (?, ?)", COLLECTION_ID, DRAFT_ID);
        jdbc.update("DELETE FROM play_log WHERE drama_id IN (?, ?)", DRAMA_A, DRAMA_B);
        jdbc.update("DELETE FROM collection_item WHERE collection_id IN (?, ?)", COLLECTION_ID, DRAFT_ID);
        jdbc.update("DELETE FROM collection WHERE id IN (?, ?)", COLLECTION_ID, DRAFT_ID);
        jdbc.update("DELETE FROM drama WHERE id IN (?, ?)", DRAMA_A, DRAMA_B);
        jdbc.update("DELETE FROM admin_user WHERE username LIKE ?", PREFIX + "%");
    }
}