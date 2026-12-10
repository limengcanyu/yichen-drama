package com.yichen.drama.media.play.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yichen.drama.auth.domain.JwtProvider;
import com.yichen.drama.infra.ffmpeg.FfmpegExecutor;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.infra.storage.StorageKey;
import com.yichen.drama.media.config.TranscodeProperties;
import com.yichen.drama.media.service.HlsTranscoder;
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
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 播放链路端到端（默认不跑）：
 * ./mvnw test -Dyc.it.play=true -Dtest=PlayGatewayIntegrationTest
 * 前置：compose 的 RustFS 在跑、本机有 ffmpeg。
 * 用真实端口跑：切片是流式响应，MockMvc 拿不到异步写出的字节。
 * 剧号用 9401，避开本地演示数据 9301。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.transcode.profiles=360p",
        "yichen.drama.transcode.timeout=3m",
        "yichen.drama.storage.auto-create-bucket=true"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.play", matches = "true")
class PlayGatewayIntegrationTest {

    private static final long DRAMA_ID = 9401;
    private static final int EPISODE_NO = 1;
    private static final long VIEWER_UID = 9401001L;

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private ObjectStorage storage;

    @Autowired
    private HlsTranscoder transcoder;

    @Autowired
    private TranscodeProperties transcodeProps;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JwtProvider jwtProvider;

    private final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void seedContent() {
        cleanContent();
        jdbc.update("""
                INSERT INTO drama (id, title, slug, total_episodes, status, published_at)
                VALUES (?, '播放联调剧', 'it-play', 5, 1, NOW(3))
                """, DRAMA_ID);
        // 1 免费可播、2 付费可播、3 免费但产物缺失、4 待转码、5 已下架
        jdbc.update("""
                INSERT INTO episode (drama_id, no, free, coin_price, status)
                VALUES (?, 1, 1, 0, 1), (?, 2, 0, 30, 1), (?, 3, 1, 0, 1),
                       (?, 4, 1, 0, 0), (?, 5, 1, 0, 3)
                """, DRAMA_ID, DRAMA_ID, DRAMA_ID, DRAMA_ID, DRAMA_ID);
    }

    @AfterEach
    void cleanContent() {
        jdbc.update("DELETE FROM episode WHERE drama_id = ?", DRAMA_ID);
        jdbc.update("DELETE FROM drama WHERE id = ?", DRAMA_ID);
    }

    @Test
    @DisplayName("免费集匿名可播：取播放信息 → 拉 master → 单档清单 → 首个切片，四步都通")
    void playChain_shouldServeRewrittenPlaylistsAndSegments() throws Exception {
        assumeTrue(FfmpegExecutor.available(transcodeProps.getFfmpegPath()), "ffmpeg 不可用，跳过");
        prepareEpisode();

        ResponseEntity<String> info = http.getForEntity(
                "/api/v1/play/{dramaId}/episodes/{episodeNo}", String.class, DRAMA_ID, EPISODE_NO);
        assertThat(info.getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode data = json.readTree(info.getBody()).get("data");
        assertThat(data.get("locked").asBoolean()).isFalse();
        String masterUrl = data.get("masterUrl").asText();
        String token = data.get("token").asText();
        assertThat(data.get("profiles").get(0).asText()).isEqualTo("360p");
        assertThat(masterUrl).contains("/api/v1/play/hls/" + DRAMA_ID + "/" + EPISODE_NO + "/master.m3u8?token=");

        // master：档位行被改写为网关绝对地址
        ResponseEntity<String> master = http.getForEntity(masterUrl, String.class);
        assertThat(master.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(master.getHeaders().getCacheControl()).contains("no-store");
        assertThat(master.getHeaders().getContentType().toString()).isEqualTo("application/vnd.apple.mpegurl");
        assertThat(master.getBody()).contains("#EXTM3U").contains("RESOLUTION=")
                .contains("/api/v1/play/hls/" + DRAMA_ID + "/" + EPISODE_NO + "/360p/index.m3u8?token=" + token);

        // 单档清单：分片行被改写
        String indexUrl = firstUri(master.getBody(), "/360p/index.m3u8");
        ResponseEntity<String> index = http.getForEntity(indexUrl, String.class);
        assertThat(index.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(index.getBody()).contains("#EXTINF")
                .contains("/api/v1/play/hls/" + DRAMA_ID + "/" + EPISODE_NO + "/360p/seg_000.ts?token=" + token);

        // 首个切片：流式转发，长度大于 0
        String segUrl = firstUri(index.getBody(), "seg_000.ts");
        ResponseEntity<byte[]> seg = http.getForEntity(segUrl, byte[].class);
        assertThat(seg.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(seg.getHeaders().getContentType().toString()).isEqualTo("video/mp2t");
        assertThat(seg.getBody()).hasSizeGreaterThan(1000);
    }

    @Test
    @DisplayName("付费集匿名：401 + 20001，前端据此跳登录")
    void paidEpisode_shouldRequireLoginWhenAnonymous() throws Exception {
        ResponseEntity<String> resp = http.getForEntity(
                "/api/v1/play/{dramaId}/episodes/{episodeNo}", String.class, DRAMA_ID, 2);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(json.readTree(resp.getBody()).get("code").asInt()).isEqualTo(20001);
    }

    @Test
    @DisplayName("付费集已登录未解锁：200 + locked，带价格但拿不到任何凭证")
    void paidEpisode_shouldReportLockedWhenLoggedIn() throws Exception {
        ResponseEntity<String> resp = withToken(
                "/api/v1/play/" + DRAMA_ID + "/episodes/2", jwtProvider.issueAccess(VIEWER_UID).value());

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode data = json.readTree(resp.getBody()).get("data");
        assertThat(data.get("locked").asBoolean()).isTrue();
        assertThat(data.get("coinPrice").asLong()).isEqualTo(30L);
        // non_null 序列化下 null 字段直接不出现，前端拿到的是「没有这个键」
        assertThat(data.hasNonNull("masterUrl")).isFalse();
        assertThat(data.hasNonNull("token")).isFalse();
        assertThat(data.hasNonNull("expiresAt")).isFalse();
        assertThat(data.get("profiles")).isEmpty();
    }

    @Test
    @DisplayName("集号不存在 30003，已下架 30004，待转码 50001")
    void episodeStateChecks() throws Exception {
        ResponseEntity<String> missing = http.getForEntity(
                "/api/v1/play/{dramaId}/episodes/{episodeNo}", String.class, DRAMA_ID, 99);
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(json.readTree(missing.getBody()).get("code").asInt()).isEqualTo(30003);

        ResponseEntity<String> offline = http.getForEntity(
                "/api/v1/play/{dramaId}/episodes/{episodeNo}", String.class, DRAMA_ID, 5);
        assertThat(offline.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(json.readTree(offline.getBody()).get("code").asInt()).isEqualTo(30004);

        ResponseEntity<String> pending = http.getForEntity(
                "/api/v1/play/{dramaId}/episodes/{episodeNo}", String.class, DRAMA_ID, 4);
        assertThat(pending.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json.readTree(pending.getBody()).get("code").asInt()).isEqualTo(50001);
    }

    @Test
    @DisplayName("集标记可播但产物缺失，仍按处理中返回 50001")
    void readyEpisodeWithoutMaster() throws Exception {
        ResponseEntity<String> resp = http.getForEntity(
                "/api/v1/play/{dramaId}/episodes/{episodeNo}", String.class, DRAMA_ID, 3);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json.readTree(resp.getBody()).get("code").asInt()).isEqualTo(50001);
    }

    @Test
    @DisplayName("token 失效、换集、篡改一律 403，且错误码为 50003")
    void gateway_shouldRejectBadToken() throws Exception {
        ResponseEntity<String> forged = http.getForEntity(
                "/api/v1/play/hls/{dramaId}/{episodeNo}/master.m3u8?token=1.forged",
                String.class, DRAMA_ID, EPISODE_NO);
        assertThat(forged.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(json.readTree(forged.getBody()).get("code").asInt()).isEqualTo(50003);

        prepareEpisode();
        String token = json.readTree(http.getForEntity("/api/v1/play/{dramaId}/episodes/{episodeNo}",
                String.class, DRAMA_ID, EPISODE_NO).getBody()).get("data").get("token").asText();

        // 用第 1 集的 token 请求第 2 集
        ResponseEntity<String> wrongEpisode = http.getForEntity(
                "/api/v1/play/hls/{dramaId}/{episodeNo}/master.m3u8?token={token}",
                String.class, DRAMA_ID, 2, token);
        assertThat(wrongEpisode.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(json.readTree(wrongEpisode.getBody()).get("code").asInt()).isEqualTo(50003);
    }

    private ResponseEntity<String> withToken(String path, String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private void prepareEpisode() throws Exception {
        if (storage.exists(StorageKey.hlsMaster(DRAMA_ID, EPISODE_NO))) {
            return;
        }
        Path work = Files.createTempDirectory("yc-play-it");
        Path sample = work.resolve("sample.mp4");
        try {
            FfmpegExecutor.execute(FfmpegExecutor.sampleCommand(transcodeProps.getFfmpegPath(), sample, 4),
                    Duration.ofMinutes(2));
            transcoder.transcodeAndUpload(DRAMA_ID, EPISODE_NO, sample);
        } finally {
            deleteTree(work);
        }
    }

    private static String firstUri(String playlist, String suffix) {
        return playlist.lines()
                .map(String::trim)
                .filter(l -> l.startsWith("http") && l.contains(suffix))
                .findFirst()
                .orElseThrow(() -> new AssertionError("playlist 中找不到 " + suffix));
    }

    private static void deleteTree(Path dir) {
        try (var walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }
}