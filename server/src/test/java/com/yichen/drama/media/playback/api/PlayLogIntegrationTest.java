package com.yichen.drama.media.playback.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.yichen.drama.auth.domain.JwtProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P3-07 播放明细：一行 = 一次播放会话，真库 + 真 Redis 跑。
 * ./mvnw test -Dyc.it.db=true -Dtest=PlayLogIntegrationTest
 * 剧号 9511、用户 9511001/9511002，避开演示数据与其他用例。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=false"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P3-07 播放明细")
class PlayLogIntegrationTest {

    private static final long DRAMA_ID = 9511;
    private static final long UID = 9511001L;
    private static final long OTHER_UID = 9511002L;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private JwtProvider jwtProvider;
    @Autowired
    private StringRedisTemplate redis;

    private String token;
    private String otherToken;

    @BeforeEach
    void seed() {
        cleanup();
        jdbc.update("""
                INSERT INTO drama (id, title, slug, total_episodes, status, published_at)
                VALUES (?, '明细联调剧', 'it-play-log', 2, 1, NOW(3))
                """, DRAMA_ID);
        jdbc.update("""
                INSERT INTO episode (drama_id, no, free, coin_price, status)
                VALUES (?, 1, 1, 0, 1), (?, 2, 1, 0, 1)
                """, DRAMA_ID, DRAMA_ID);
        jdbc.update("INSERT INTO app_user (id, phone, nickname, status) VALUES (?, '13900009511', '明细用户', 1)",
                UID);
        jdbc.update("INSERT INTO app_user (id, phone, nickname, status) VALUES (?, '13900009512', '别人', 1)",
                OTHER_UID);
        token = jwtProvider.issueAccess(UID).value();
        otherToken = jwtProvider.issueAccess(OTHER_UID).value();
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM play_log WHERE uid IN (?, ?)", UID, OTHER_UID);
        jdbc.update("DELETE FROM play_record WHERE uid IN (?, ?)", UID, OTHER_UID);
        for (long uid : new long[]{UID, OTHER_UID}) {
            List<String> keys = redis.keys("yc:v1:play:sess:" + uid + ":*").stream().toList();
            if (!keys.isEmpty()) {
                redis.delete(keys);
            }
        }
        jdbc.update("DELETE FROM episode WHERE drama_id = ?", DRAMA_ID);
        jdbc.update("DELETE FROM drama WHERE id = ?", DRAMA_ID);
        jdbc.update("DELETE FROM app_user WHERE id IN (?, ?)", UID, OTHER_UID);
    }

    @Test
    @DisplayName("首次上报开一条会话，Redis 里留下带 TTL 的会话键")
    void firstReportOpensSession() {
        report(token, 1, 12, 120);

        assertThat(rows(UID)).isEqualTo(1);
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT started_at, last_at, max_position_sec, finished FROM play_log WHERE uid = ?", UID);
        assertThat(row.get("max_position_sec")).isEqualTo(12);
        assertThat(row.get("finished")).isEqualTo(0);
        assertThat(row.get("started_at")).isEqualTo(row.get("last_at"));

        String key = sessionKey(UID, episodeId(1));
        assertThat(key).isNotBlank();
        Long ttl = redis.getExpire(key);
        assertThat(ttl).isPositive().isLessThanOrEqualTo(30 * 60);
    }

    @Test
    @DisplayName("30 分钟内继续上报合并同一行，位置取最大不回退")
    void secondReportMerges() {
        report(token, 1, 30, 120);
        report(token, 1, 18, 120);
        report(token, 1, 45, 120);

        assertThat(rows(UID)).isEqualTo(1);
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT max_position_sec, last_at FROM play_log WHERE uid = ?", UID);
        assertThat(row.get("max_position_sec")).isEqualTo(45);
    }

    @Test
    @DisplayName("完播后会话结束，再看同一集算第二次播放")
    void finishedEndsSession() {
        report(token, 1, 115, 120);
        assertThat(jdbc.queryForObject("SELECT finished FROM play_log WHERE uid = ?", Integer.class, UID))
                .isEqualTo(1);
        assertThat(redis.hasKey(sessionKey(UID, episodeId(1)))).isFalse();

        report(token, 1, 10, 120);
        assertThat(rows(UID)).isEqualTo(2);
        // 第二场只看了 10 秒，明细不能继承上一场的完播标记与位置
        Map<String, Object> second = jdbc.queryForMap(
                "SELECT max_position_sec, finished FROM play_log WHERE uid = ? ORDER BY id DESC LIMIT 1", UID);
        assertThat(second.get("max_position_sec")).isEqualTo(10);
        assertThat(second.get("finished")).isEqualTo(0);
    }

    @Test
    @DisplayName("不同用户、不同集各自一条，互不串行")
    void separateUsersAndEpisodes() {
        report(token, 1, 20, 120);
        report(token, 2, 20, 120);
        report(otherToken, 1, 20, 120);

        assertThat(rows(UID)).isEqualTo(2);
        assertThat(rows(OTHER_UID)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(DISTINCT episode_id) FROM play_log WHERE uid = ?", Integer.class, UID))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("当月会话落在当月分区，不会掉进 pmax")
    void hitsCurrentPartition() {
        report(token, 1, 20, 120);

        String partition = "p" + YearMonth.now(ZONE).toString().replace("-", "");
        Integer inPartition = jdbc.queryForObject(
                "SELECT COUNT(*) FROM play_log PARTITION (" + partition + ") WHERE uid = ?",
                Integer.class, UID);
        assertThat(inPartition).isEqualTo(1);
    }

    @Test
    @DisplayName("看板播放次数按会话计，播放集数按用户×集去重")
    void dashboardUsesSessions() {
        long playsBefore = todayPlays();
        long episodesBefore = todayEpisodes();

        report(token, 1, 20, 120);
        report(token, 1, 40, 120);   // 合并，仍是同一次播放
        report(token, 2, 20, 120);   // 另一集，第二次播放

        assertThat(todayPlays()).isEqualTo(playsBefore + 2);
        assertThat(todayEpisodes()).isEqualTo(episodesBefore + 2);
    }

    @Test
    @DisplayName("进度上报失败不影响明细口径校验：未解锁集不写明细")
    void rejectedReportWritesNothing() {
        // 第 3 集不存在 → 30003，明细不该出现
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        ResponseEntity<JsonNode> resp = http.exchange("/api/v1/playback/progress", HttpMethod.POST,
                new HttpEntity<>(Map.of("dramaId", DRAMA_ID, "episodeNo", 9,
                        "positionSec", 10, "durationSec", 120), headers), JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(rows(UID)).isZero();
    }

    private long todayPlays() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM play_log WHERE started_at >= ?",
                Long.class, java.time.LocalDate.now(ZONE).atStartOfDay());
    }

    private long todayEpisodes() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM (SELECT DISTINCT uid, episode_id FROM play_log WHERE started_at >= ?) t",
                Long.class, java.time.LocalDate.now(ZONE).atStartOfDay());
    }

    private long rows(long uid) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM play_log WHERE uid = ?", Long.class, uid);
    }

    private long episodeId(int no) {
        return jdbc.queryForObject("SELECT id FROM episode WHERE drama_id = ? AND no = ?",
                Long.class, DRAMA_ID, no);
    }

    private String sessionKey(long uid, long episodeId) {
        String key = "yc:v1:play:sess:" + uid + ":" + episodeId;
        return Boolean.TRUE.equals(redis.hasKey(key)) ? key : "";
    }

    private void report(String bearer, int episodeNo, int positionSec, int durationSec) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(bearer);
        ResponseEntity<JsonNode> resp = http.exchange("/api/v1/playback/progress", HttpMethod.POST,
                new HttpEntity<>(Map.of("dramaId", DRAMA_ID, "episodeNo", episodeNo,
                        "positionSec", positionSec, "durationSec", durationSec), headers), JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}