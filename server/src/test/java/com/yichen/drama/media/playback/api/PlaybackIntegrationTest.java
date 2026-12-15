package com.yichen.drama.media.playback.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yichen.drama.auth.domain.JwtProvider;
import com.yichen.drama.media.playback.service.PlaybackService;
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
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 播放进度与历史打到真 MySQL（默认不跑）：
 * ./mvnw test -Dyc.it.db=true -Dtest=PlaybackIntegrationTest
 * 剧号用 9501、用户 9501001，避开演示数据与其他用例。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=false"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
class PlaybackIntegrationTest {

    private static final long DRAMA_ID = 9501;
    private static final long UID = 9501001L;

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JwtProvider jwtProvider;

    @Autowired
    private PlaybackService playbackService;

    @Autowired
    private StringRedisTemplate redis;

    private final ObjectMapper json = new ObjectMapper();

    private String token;

    @BeforeEach
    void seed() {
        cleanup();
        jdbc.update("""
                INSERT INTO drama (id, title, slug, total_episodes, status, published_at)
                VALUES (?, '进度联调剧', 'it-playback', 3, 1, NOW(3))
                """, DRAMA_ID);
        // 1 免费、2 付费、3 待转码
        jdbc.update("""
                INSERT INTO episode (drama_id, no, free, coin_price, status)
                VALUES (?, 1, 1, 0, 1), (?, 2, 0, 30, 1), (?, 3, 1, 0, 0)
                """, DRAMA_ID, DRAMA_ID, DRAMA_ID);
        jdbc.update("INSERT INTO app_user (id, phone, nickname, status) VALUES (?, '13900009501', '进度用户', 1)",
                UID);
        token = jwtProvider.issueAccess(UID).value();
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM play_record WHERE uid = ?", UID);
        jdbc.update("DELETE FROM play_log WHERE uid = ?", UID);
        List<String> keys = redis.keys("yc:v1:play:sess:" + UID + ":*").stream().toList();
        if (!keys.isEmpty()) {
            redis.delete(keys);
        }
        jdbc.update("DELETE FROM episode WHERE drama_id = ?", DRAMA_ID);
        jdbc.update("DELETE FROM drama WHERE id = ?", DRAMA_ID);
        jdbc.update("DELETE FROM app_user WHERE id = ?", UID);
    }

    @Test
    @DisplayName("上报后进度落库，再报更小值不会回退")
    void reportNeverGoesBack() throws Exception {
        JsonNode first = report(1, 42, 120, HttpStatus.OK);
        assertThat(first.path("positionSec").asInt()).isEqualTo(42);
        assertThat(first.path("finished").asBoolean()).isFalse();

        JsonNode back = report(1, 10, 120, HttpStatus.OK);
        assertThat(back.path("positionSec").asInt()).isEqualTo(42);

        Integer stored = jdbc.queryForObject(
                "SELECT position_sec FROM play_record WHERE uid = ? AND episode_no = 1", Integer.class, UID);
        assertThat(stored).isEqualTo(42);
    }

    @Test
    @DisplayName("看到 95% 标记完成，续播点归零")
    void finishedResetsResume() throws Exception {
        report(1, 115, 120, HttpStatus.OK);

        assertThat(playbackService.resumeAt(UID, DRAMA_ID, 1)).isZero();
        assertThat(playbackService.resumeAt(null, DRAMA_ID, 1)).isZero();
    }

    @Test
    @DisplayName("未看完时续播点等于上报位置")
    void resumeKeepsPosition() throws Exception {
        report(1, 42, 120, HttpStatus.OK);

        assertThat(playbackService.resumeAt(UID, DRAMA_ID, 1)).isEqualTo(42);
        assertThat(playbackService.resumeAt(UID, DRAMA_ID, 2)).isZero();
    }

    @Test
    @DisplayName("同一部剧看过两集，历史只出一条（最近那集），total 按剧算")
    void historyGroupsByDrama() throws Exception {
        // 本用例只看历史聚合，把第 2 集放开，免得撞上付费拦截
        jdbc.update("UPDATE episode SET free = 1, coin_price = 0 WHERE drama_id = ? AND no = 2", DRAMA_ID);
        report(1, 115, 120, HttpStatus.OK);
        report(2, 30, 120, HttpStatus.OK);

        JsonNode body = get("/api/v1/user/history?page=1&size=20", token, HttpStatus.OK).path("data");
        assertThat(body.path("total").asLong()).isEqualTo(1);
        assertThat(body.path("list")).hasSize(1);
        JsonNode item = body.path("list").get(0);
        assertThat(item.path("dramaId").asLong()).isEqualTo(DRAMA_ID);
        assertThat(item.path("episodeNo").asInt()).isEqualTo(2);
        assertThat(item.path("positionSec").asInt()).isEqualTo(30);
        assertThat(item.path("finished").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("观看历史按最近观看倒序并带百分比")
    void historyListsRecent() throws Exception {
        report(1, 42, 120, HttpStatus.OK);
        report(1, 60, 120, HttpStatus.OK);

        JsonNode body = get("/api/v1/user/history?page=1&size=20", token, HttpStatus.OK).path("data");
        assertThat(body.path("total").asLong()).isEqualTo(1);
        JsonNode item = body.path("list").get(0);
        assertThat(item.path("dramaId").asLong()).isEqualTo(DRAMA_ID);
        assertThat(item.path("title").asText()).isEqualTo("进度联调剧");
        assertThat(item.path("episodeNo").asInt()).isEqualTo(1);
        assertThat(item.path("positionSec").asInt()).isEqualTo(60);
        assertThat(item.path("percent").asInt()).isEqualTo(50);
        assertThat(item.path("watchedAt").asLong()).isPositive();
    }

    @Test
    @DisplayName("只看了一眼就退的那次不算看过：历史与续播都跳过 position 0")
    void zeroProgressIsNotWatched() throws Exception {
        report(1, 0, 120, HttpStatus.OK);

        JsonNode history = get("/api/v1/user/history?page=1&size=20", token, HttpStatus.OK).path("data");
        assertThat(history.path("total").asLong()).isZero();
        assertThat(history.path("list")).isEmpty();

        // 详情页的「上次看到第 N 集」同样不该亮一个空进度
        assertThat(get("/api/v1/user/progress/" + DRAMA_ID, token, HttpStatus.OK).path("data").isMissingNode())
                .isTrue();
    }

    @Test
    @DisplayName("按剧取最近一次进度：同剧多集取 updated_at 最新的那条")
    void latestProgressForDrama() throws Exception {
        report(1, 42, 120, HttpStatus.OK);
        // 付费集走接口上报会被拒，这里直接补一条更晚的记录，只验查询取最新
        Long ep2 = jdbc.queryForObject("SELECT id FROM episode WHERE drama_id = ? AND no = 2", Long.class, DRAMA_ID);
        jdbc.update("""
                INSERT INTO play_record (uid, drama_id, episode_id, episode_no, position_sec, duration_sec, finished, created_at, updated_at)
                VALUES (?, ?, ?, 2, 30, 120, 0, NOW(3), DATE_ADD(NOW(3), INTERVAL 1 MINUTE))
                """, UID, DRAMA_ID, ep2);

        JsonNode data = get("/api/v1/user/progress/" + DRAMA_ID, token, HttpStatus.OK).path("data");

        assertThat(data.path("dramaId").asLong()).isEqualTo(DRAMA_ID);
        assertThat(data.path("episodeNo").asInt()).isEqualTo(2);
        assertThat(data.path("positionSec").asInt()).isEqualTo(30);
        assertThat(data.path("percent").asInt()).isEqualTo(25);
        assertThat(data.path("finished").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("没看过的剧不带 data 字段（全局 non_null），未登录 401")
    void latestProgressEmpty() {
        JsonNode body = get("/api/v1/user/progress/" + DRAMA_ID, token, HttpStatus.OK);

        assertThat(body.path("code").asInt()).isZero();
        // 全局 default-property-inclusion: non_null，null 的 data 直接不出现
        assertThat(body.has("data")).isFalse();
        assertThat(get("/api/v1/user/progress/" + DRAMA_ID, null, HttpStatus.UNAUTHORIZED)
                .path("code").asInt()).isEqualTo(20001);
    }

    @Test
    @DisplayName("未登录上报与查历史都返回 401")
    void anonymousRejected() {
        assertThat(post("/api/v1/playback/progress", null, Map.of(
                "dramaId", DRAMA_ID, "episodeNo", 1, "positionSec", 10, "durationSec", 120))
                .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(get("/api/v1/user/history", null, HttpStatus.UNAUTHORIZED)
                .path("code").asInt()).isEqualTo(20001);
    }

    @Test
    @DisplayName("付费未解锁的集不能上报进度")
    void lockedEpisodeRejected() {
        JsonNode body = post("/api/v1/playback/progress", token, Map.of(
                "dramaId", DRAMA_ID, "episodeNo", 2, "positionSec", 10, "durationSec", 120)).getBody();
        assertThat(body.path("code").asInt()).isEqualTo(30005);
    }

    @Test
    @DisplayName("集号不存在与待转码的集分别报 30003、50001")
    void invalidEpisode() {
        assertThat(report(99, 10, 120, HttpStatus.NOT_FOUND).path("code").asInt()).isEqualTo(30003);
        assertThat(report(3, 10, 120, HttpStatus.CONFLICT).path("code").asInt()).isEqualTo(50001);
    }

    /** 成功时取 data 体，失败时取整个 Result（错误码在顶层）。 */
    private JsonNode report(int episodeNo, int positionSec, int durationSec, HttpStatus expect) {
        ResponseEntity<JsonNode> resp = post("/api/v1/playback/progress", token, Map.of(
                "dramaId", DRAMA_ID, "episodeNo", episodeNo,
                "positionSec", positionSec, "durationSec", durationSec));
        assertThat(resp.getStatusCode()).isEqualTo(expect);
        JsonNode body = resp.getBody();
        return expect.is2xxSuccessful() ? body.path("data") : body;
    }

    private ResponseEntity<JsonNode> post(String path, String bearer, Map<String, ?> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (bearer != null) {
            headers.setBearerAuth(bearer);
        }
        return http.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), JsonNode.class);
    }

    private JsonNode get(String path, String bearer, HttpStatus expect) {
        HttpHeaders headers = new HttpHeaders();
        if (bearer != null) {
            headers.setBearerAuth(bearer);
        }
        ResponseEntity<JsonNode> resp = http.exchange(path, HttpMethod.GET,
                new HttpEntity<>(headers), JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(expect);
        return resp.getBody();
    }
}
