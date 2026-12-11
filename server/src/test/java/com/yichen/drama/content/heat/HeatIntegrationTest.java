package com.yichen.drama.content.heat;

import com.fasterxml.jackson.databind.JsonNode;
import com.yichen.drama.auth.domain.JwtProvider;
import com.yichen.drama.content.heat.domain.HeatRules;
import com.yichen.drama.content.heat.service.HeatFlushService;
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

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P3-08 热度计数：真库 + 真 Redis 跑。
 * ./mvnw test -Dyc.it.db=true -Dtest=HeatIntegrationTest
 * 剧号 9521、用户 9521001，避开演示数据（9301-9303）与其他用例（95xx/96xx/97xx）。
 * 关闭落库任务，测试里直接调 HeatFlushService，避免与 5 分钟批次互相干扰。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=false",
        "yichen.drama.heat.flush-enabled=false"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P3-08 热度计数")
class HeatIntegrationTest {

    private static final long DRAMA_ID = 9521L;
    private static final long UID = 9521001L;
    private static final int PAID_NO = 2;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private JwtProvider jwtProvider;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private HeatFlushService flushService;

    private String token;

    @BeforeEach
    void seed() {
        clean();
        jdbc.update("""
                INSERT INTO drama (id, title, slug, total_episodes, heat, hot_score, status, published_at,
                                   created_at, updated_at)
                VALUES (?, '热度联调剧', 'heat-it', 2, 0, 0, 1, NOW(3), NOW(3), NOW(3))
                """, DRAMA_ID);
        jdbc.update("""
                INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status, created_at, updated_at)
                VALUES (?, 1, '第1集', 120, 1, 0, 1, NOW(3), NOW(3))
                """, DRAMA_ID);
        jdbc.update("""
                INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status, created_at, updated_at)
                VALUES (?, 2, '第2集', 120, 0, 30, 1, NOW(3), NOW(3))
                """, DRAMA_ID);
        jdbc.update("INSERT INTO app_user (id, phone, nickname, status) VALUES (?, '13900009521', '热度用户', 1)",
                UID);
        jdbc.update("""
                INSERT INTO coin_account (uid, balance, total_earned, total_spent, version, created_at, updated_at)
                VALUES (?, 100, 100, 0, 0, NOW(3), NOW(3))
                """, UID);
        token = jwtProvider.issueAccess(UID).value();
    }

    @AfterEach
    void cleanup() {
        clean();
        jdbc.update("DELETE FROM app_user WHERE id = ?", UID);
    }

    @Test
    @DisplayName("一次播放会话只加 1 分，续写不加")
    void playOncePerSession() {
        report(1, 10, 120);
        report(1, 30, 120);
        report(1, 60, 120);

        assertThat(dailyScore()).isEqualTo(1);
    }

    @Test
    @DisplayName("完播加 3 分，同一人同一集同一天只算一次")
    void finishOncePerDay() {
        report(1, 115, 120);
        assertThat(dailyScore()).isEqualTo(4); // 播放 1 + 完播 3

        // 完播结束后会话已删，再看是第二次播放：+1，完播不再重复加分
        report(1, 118, 120);
        assertThat(dailyScore()).isEqualTo(5);
    }

    @Test
    @DisplayName("解锁加 5 分，重复解锁不再加")
    void unlockOnce() {
        int first = unlock(PAID_NO);
        assertThat(first).isEqualTo(200);
        assertThat(dailyScore()).isEqualTo(5);

        int again = unlock(PAID_NO);
        assertThat(again).isEqualTo(200);
        assertThat(dailyScore()).isEqualTo(5);
    }

    @Test
    @DisplayName("落库把当日总分加到 heat，重复执行不重复累加")
    void flushIsIdempotent() {
        report(1, 115, 120);      // 4
        assertThat(unlock(PAID_NO)).isEqualTo(200); // +5 = 9

        LocalDate today = LocalDate.now(ZONE);
        assertThat(flushService.flush(today)).isGreaterThanOrEqualTo(1);

        assertThat(heat()).isEqualTo(9);
        // heat 9、当日 9、第 0 天 → 历史 0，当日 9×3
        assertThat(hotScore()).isEqualTo(27);

        // 再刷一次：本剧已刷标记生效，heat 不应再变（ZSET 里可能有别的剧，不看返回值）
        flushService.flush(today);
        assertThat(heat()).isEqualTo(9);
    }

    @Test
    @DisplayName("凌晨全量重算按公式覆盖 hot_score，不看已刷标记")
    void recomputeAllUsesFormula() {
        report(1, 10, 120); // 1 分，未落库
        jdbc.update("UPDATE drama SET heat = 100 WHERE id = ?", DRAMA_ID);

        flushService.recomputeAll();
        // heat 100、当日 1、第 0 天 → 99 + 3
        assertThat(hotScore()).isEqualTo(102);
    }

    @Test
    @DisplayName("未上线剧不参与全量重算")
    void recomputeSkipsOfflineDrama() {
        jdbc.update("UPDATE drama SET status = 2, heat = 500, hot_score = 500 WHERE id = ?", DRAMA_ID);

        flushService.recomputeAll();

        assertThat(hotScore()).isEqualTo(500);
    }

    private void report(int episodeNo, int positionSec, int durationSec) {
        ResponseEntity<JsonNode> resp = post("/api/v1/playback/progress", token,
                Map.of("dramaId", DRAMA_ID, "episodeNo", episodeNo,
                        "positionSec", positionSec, "durationSec", durationSec));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private int unlock(int episodeNo) {
        return post("/api/v1/wallet/unlock", token,
                Map.of("dramaId", DRAMA_ID, "episodeNo", episodeNo)).getStatusCode().value();
    }

    private ResponseEntity<JsonNode> post(String path, String bearer, Map<String, Object> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (bearer != null) {
            headers.setBearerAuth(bearer);
        }
        return http.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), JsonNode.class);
    }

    private double dailyScore() {
        Double score = redis.opsForZSet().score(HeatRules.dailyKey(LocalDate.now(ZONE)),
                String.valueOf(DRAMA_ID));
        return score == null ? 0 : score;
    }

    private long heat() {
        return jdbc.queryForObject("SELECT heat FROM drama WHERE id = ?", Long.class, DRAMA_ID);
    }

    private int hotScore() {
        return jdbc.queryForObject("SELECT hot_score FROM drama WHERE id = ?", Integer.class, DRAMA_ID);
    }

    private void clean() {
        LocalDate today = LocalDate.now(ZONE);
        redis.opsForZSet().remove(HeatRules.dailyKey(today), String.valueOf(DRAMA_ID));
        redis.opsForZSet().remove(HeatRules.flushedKey(today), String.valueOf(DRAMA_ID));
        jdbc.queryForList("SELECT id FROM episode WHERE drama_id = ?", Long.class, DRAMA_ID)
                .forEach(id -> redis.delete(HeatRules.finishDedupKey(today, UID, id)));
        jdbc.update("DELETE FROM play_log WHERE drama_id = ?", DRAMA_ID);
        jdbc.update("DELETE FROM play_record WHERE uid = ?", UID);
        jdbc.update("DELETE FROM unlock_record WHERE uid = ?", UID);
        jdbc.update("DELETE FROM coin_flow WHERE uid = ?", UID);
        jdbc.update("DELETE FROM coin_account WHERE uid = ?", UID);
        jdbc.update("DELETE FROM episode WHERE drama_id = ?", DRAMA_ID);
        jdbc.update("DELETE FROM drama WHERE id = ?", DRAMA_ID);
    }
}