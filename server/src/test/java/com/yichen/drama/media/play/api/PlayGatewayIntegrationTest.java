package com.yichen.drama.media.play.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yichen.drama.infra.ffmpeg.FfmpegExecutor;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.infra.storage.StorageKey;
import com.yichen.drama.media.config.TranscodeProperties;
import com.yichen.drama.media.service.HlsTranscoder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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

    private static final long DRAMA_ID = 9301;
    private static final int EPISODE_NO = 1;

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private ObjectStorage storage;

    @Autowired
    private HlsTranscoder transcoder;

    @Autowired
    private TranscodeProperties transcodeProps;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    @DisplayName("取播放信息 → 拉 master → 拉单档清单 → 拉首个切片，四步都通")
    void playChain_shouldServeRewrittenPlaylistsAndSegments() throws Exception {
        assumeTrue(FfmpegExecutor.available(transcodeProps.getFfmpegPath()), "ffmpeg 不可用，跳过");
        prepareEpisode();

        ResponseEntity<String> info = http.getForEntity(
                "/api/v1/play/{dramaId}/episodes/{episodeNo}", String.class, DRAMA_ID, EPISODE_NO);
        assertThat(info.getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode data = json.readTree(info.getBody()).get("data");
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

    @Test
    @DisplayName("未转码的集返回 50001 处理中")
    void info_shouldReportTranscodingWhenMasterMissing() throws Exception {
        ResponseEntity<String> resp = http.getForEntity(
                "/api/v1/play/{dramaId}/episodes/{episodeNo}", String.class, DRAMA_ID, 99);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json.readTree(resp.getBody()).get("code").asInt()).isEqualTo(50001);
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