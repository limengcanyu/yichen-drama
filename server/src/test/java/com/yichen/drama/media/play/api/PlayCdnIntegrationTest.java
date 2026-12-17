package com.yichen.drama.media.play.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.infra.storage.StorageKey;
import com.yichen.drama.media.play.service.CdnUrlSigner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * CDN 私有回源端到端（默认不跑）：
 * ./mvnw test -Dyc.it.cdn=true -Dtest=PlayCdnIntegrationTest
 *
 * <p>真实起一个 nginx:alpine 当「CDN」，用 deploy/cdn 的模板渲染配置，
 * 回源到本测试进程的固定端口。验证的不是 Java 自己算签名对不对，而是
 * 「nginx 的 secure_link 认不认我们的签名、回源头缺了是不是真 403、缓存与 Range 行为是否符合预期」。
 * 前置：Docker 在跑、MySQL 与 RustFS 可用（与其它 IT 一致）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {
        "server.port=" + PlayCdnIntegrationTest.APP_PORT,
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=true",
        "yichen.drama.play.cdn.enabled=true",
        "yichen.drama.play.cdn.sign-secret=" + PlayCdnIntegrationTest.SIGN_SECRET,
        "yichen.drama.play.cdn.origin-secret=" + PlayCdnIntegrationTest.ORIGIN_SECRET,
        "yichen.drama.play.cdn.sign-ttl=2h"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.cdn", matches = "true")
class PlayCdnIntegrationTest {

    static final int APP_PORT = 18099;
    static final String SIGN_SECRET = "it-cdn-sign-secret";
    static final String ORIGIN_SECRET = "it-cdn-origin-secret";

    private static final long DRAMA_ID = 9402;
    private static final int EPISODE_NO = 1;
    private static final String PROFILE = "360p";
    private static final int SEGMENT_BYTES = 3000;

    private static GenericContainer<?> cdn;

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private ObjectStorage storage;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private CdnUrlSigner signer;

    private final ObjectMapper json = new ObjectMapper();

    @BeforeAll
    static void startCdn() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(
                DockerClientFactory.instance().isDockerAvailable(), "Docker 不可用，跳过");
        Path root = Path.of("..", "deploy", "cdn");
        Path mainTemplate = root.resolve("cdn.conf.template");
        Path proxyTemplate = root.resolve("proxy-common.conf.template");
        org.junit.jupiter.api.Assumptions.assumeTrue(
                Files.exists(mainTemplate) && Files.exists(proxyTemplate), "缺少 deploy/cdn 模板，跳过");

        String proxy = Files.readString(proxyTemplate)
                .replace("${YC_CDN_ORIGIN_SECRET}", ORIGIN_SECRET);
        String conf = Files.readString(mainTemplate)
                .replace("${YC_CDN_SECRET}", SIGN_SECRET)
                .replace("${YC_APP_UPSTREAM}", "host.docker.internal:" + APP_PORT)
                .replace("${YC_CDN_CACHE_SIZE}", "64m")
                // 单文件塞进容器：不依赖容器内目录结构
                .replace("include /etc/nginx/cdn-rendered/proxy.conf;", proxy);
        Path rendered = Files.createTempFile("yc-cdn-it", ".conf");
        Files.writeString(rendered, conf);

        cdn = new GenericContainer<>(DockerImageName.parse("nginx:alpine"))
                .withExposedPorts(80)
                .withCopyFileToContainer(MountableFile.forHostPath(rendered),
                        "/etc/nginx/conf.d/default.conf")
                .withCommand("sh", "-c",
                        "mkdir -p /var/cache/nginx/hls && chown -R nginx:nginx /var/cache/nginx"
                                + " && nginx -g 'daemon off;'")
                .waitingFor(Wait.forHttp("/cdn-health").forStatusCode(200));
        cdn.start();
    }

    @DynamicPropertySource
    static void cdnBaseUrl(DynamicPropertyRegistry registry) {
        registry.add("yichen.drama.play.cdn.base-url",
                () -> "http://localhost:" + cdn.getMappedPort(80));
    }

    @BeforeEach
    void seed() throws Exception {
        clean();
        jdbc.update("""
                INSERT INTO drama (id, title, slug, total_episodes, status, published_at)
                VALUES (?, 'CDN 回源联调剧', 'it-cdn', 1, 1, NOW(3))
                """, DRAMA_ID);
        jdbc.update("INSERT INTO episode (drama_id, no, free, coin_price, status) VALUES (?, ?, 1, 0, 1)",
                DRAMA_ID, EPISODE_NO);

        put(StorageKey.hlsMaster(DRAMA_ID, EPISODE_NO), """
                #EXTM3U
                #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
                %s/index.m3u8
                """.formatted(PROFILE));
        put(StorageKey.hlsFile(DRAMA_ID, EPISODE_NO, PROFILE, "index.m3u8"), """
                #EXTM3U
                #EXT-X-TARGETDURATION:6
                #EXTINF:6.000,
                seg_000.ts
                #EXTINF:6.000,
                seg_001.ts
                #EXT-X-ENDLIST
                """);
        put(StorageKey.hlsFile(DRAMA_ID, EPISODE_NO, PROFILE, "seg_000.ts"), segmentContent());
        put(StorageKey.hlsFile(DRAMA_ID, EPISODE_NO, PROFILE, "seg_001.ts"), segmentContent());
    }

    @AfterEach
    void clean() {
        storage.deletePrefix("hls/" + DRAMA_ID + "/");
        jdbc.update("DELETE FROM episode WHERE drama_id = ?", DRAMA_ID);
        jdbc.update("DELETE FROM drama WHERE id = ?", DRAMA_ID);
    }

    @Test
    @DisplayName("info 给的是 CDN 地址；清单逐段签名；切片经 CDN 可取到且第二次命中缓存")
    void fullChain_throughCdn() throws Exception {
        String masterUrl = masterUrl();
        assertThat(masterUrl).startsWith("http://localhost:")
                .contains("/hls/" + DRAMA_ID + "/" + EPISODE_NO + "/master.m3u8?exp=")
                .contains("&sig=")
                .doesNotContain("/api/v1/play");

        ResponseEntity<String> master = http.getForEntity(masterUrl, String.class);
        assertThat(master.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(master.getHeaders().getCacheControl()).contains("no-store");
        String indexUrl = firstUri(master.getBody());
        assertThat(indexUrl).startsWith("http://localhost:")
                .contains("/hls/" + DRAMA_ID + "/" + EPISODE_NO + "/" + PROFILE + "/index.m3u8?exp=");

        ResponseEntity<String> index = http.getForEntity(indexUrl, String.class);
        assertThat(index.getStatusCode()).isEqualTo(HttpStatus.OK);
        String segUrl = firstUri(index.getBody());

        ResponseEntity<byte[]> first = http.getForEntity(segUrl, byte[].class);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(first.getHeaders().getContentType().toString()).isEqualTo("video/mp2t");
        assertThat(first.getBody()).hasSize(SEGMENT_BYTES);
        assertThat(first.getHeaders().getFirst("X-Cache-Status")).isEqualTo("MISS");

        ResponseEntity<byte[]> second = http.getForEntity(segUrl, byte[].class);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(second.getHeaders().getFirst("X-Cache-Status")).isEqualTo("HIT");
        assertThat(second.getBody()).isEqualTo(first.getBody());
    }

    @Test
    @DisplayName("改签名、换集号、过期：CDN 侧一律拦住（403 / 410）")
    void cdn_shouldRejectTamperedSignature() throws Exception {
        String masterUrl = masterUrl();
        String origin = masterUrl.substring(0, masterUrl.indexOf("/hls/"));

        String tampered = masterUrl.replaceAll("sig=[^&]+", "sig=AAAAAAAAAAAAAAAAAAAAAA");
        assertThat(http.getForEntity(tampered, String.class).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // 同一个 sig 换到别的集号上：签名绑的是完整 URI，必须失效
        String movedPath = masterUrl.replace("/hls/" + DRAMA_ID + "/" + EPISODE_NO + "/",
                "/hls/" + DRAMA_ID + "/9/");
        assertThat(http.getForEntity(movedPath, String.class).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // 签名正确但已过期：nginx 的 $secure_link 为 "0"，与「签名不对」区分成 410
        String path = "/hls/" + DRAMA_ID + "/" + EPISODE_NO + "/master.m3u8";
        long past = System.currentTimeMillis() / 1000 - 60;
        String expired = origin + path + "?exp=" + past + "&sig=" + signer.sign(path, past);
        assertThat(http.getForEntity(expired, String.class).getStatusCode()).isEqualTo(HttpStatus.GONE);
    }

    @Test
    @DisplayName("绕过 CDN 直连源站：带回源头 200，不带 403")
    void origin_shouldRequireOriginHeader() {
        String direct = "http://localhost:" + APP_PORT + "/api/v1/play/hls/" + DRAMA_ID + "/"
                + EPISODE_NO + "/master.m3u8";

        assertThat(http.getForEntity(direct, String.class).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        HttpHeaders headers = new HttpHeaders();
        headers.set(PlayCdnGuard.ORIGIN_HEADER, ORIGIN_SECRET);
        ResponseEntity<String> ok = http.exchange(direct, HttpMethod.GET, new HttpEntity<>(headers), String.class);
        assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.OK);
        // 回源响应里是 CDN 地址，不是应用自己的地址
        assertThat(ok.getBody()).contains("http://localhost:").doesNotContain("/api/v1/play/hls/");

        headers.set(PlayCdnGuard.ORIGIN_HEADER, "wrong");
        assertThat(http.exchange(direct, HttpMethod.GET, new HttpEntity<>(headers), String.class).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("Range：区间请求 206 且字节对得上，起点越界 416")
    void range_shouldServePartialContent() throws Exception {
        String segUrl = firstUri(http.getForEntity(
                firstUri(http.getForEntity(masterUrl(), String.class).getBody()), String.class).getBody());

        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.RANGE, "bytes=0-1023");
        ResponseEntity<byte[]> part = http.exchange(segUrl, HttpMethod.GET, new HttpEntity<>(headers), byte[].class);

        assertThat(part.getStatusCode()).isEqualTo(HttpStatus.PARTIAL_CONTENT);
        assertThat(part.getHeaders().getFirst(HttpHeaders.CONTENT_RANGE))
                .isEqualTo("bytes 0-1023/" + SEGMENT_BYTES);
        assertThat(part.getHeaders().getContentLength()).isEqualTo(1024);
        assertThat(part.getBody()).hasSize(1024);
        assertThat(part.getBody()).isEqualTo(java.util.Arrays.copyOf(segmentContent(), 1024));

        HttpHeaders beyond = new HttpHeaders();
        beyond.set(HttpHeaders.RANGE, "bytes=" + (SEGMENT_BYTES + 10) + "-");
        ResponseEntity<byte[]> bad = http.exchange(segUrl, HttpMethod.GET, new HttpEntity<>(beyond), byte[].class);
        assertThat(bad.getStatusCode()).isEqualTo(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE);
    }

    /** 走应用 info 拿 masterUrl（应用自己签的，不是测试自己拼的）。 */
    private String masterUrl() throws Exception {
        ResponseEntity<String> info = http.getForEntity(
                "/api/v1/play/{dramaId}/episodes/{episodeNo}", String.class, DRAMA_ID, EPISODE_NO);
        assertThat(info.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode data = json.readTree(info.getBody()).get("data");
        assertThat(data.get("locked").asBoolean()).isFalse();
        assertThat(data.get("profiles").get(0).asText()).isEqualTo(PROFILE);
        return data.get("masterUrl").asText();
    }

    /** 清单里最后一个 URI 行（master 只有一行，index 有多行，取第一行即可）。 */
    private String firstUri(String playlist) {
        List<String> lines = new ArrayList<>();
        for (String raw : playlist.split("\n")) {
            String line = raw.trim();
            if (!line.isEmpty() && !line.startsWith("#")) {
                lines.add(line);
            }
        }
        assertThat(lines).as("清单里应当有 URI 行：%s", playlist).isNotEmpty();
        return lines.get(0);
    }

    private void put(String key, String text) throws Exception {
        Path tmp = Files.createTempFile("yc-hls", ".txt");
        Files.writeString(tmp, text, StandardCharsets.UTF_8);
        storage.put(key, tmp, "application/vnd.apple.mpegurl");
        Files.deleteIfExists(tmp);
    }

    private void put(String key, byte[] bytes) throws Exception {
        Path tmp = Files.createTempFile("yc-hls", ".ts");
        Files.write(tmp, bytes);
        storage.put(key, tmp, "video/mp2t");
        Files.deleteIfExists(tmp);
    }

    /** 内容可重复推演：Range 断言要能逐字节比对。 */
    private static byte[] segmentContent() {
        byte[] bytes = new byte[SEGMENT_BYTES];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) (i % 251);
        }
        return bytes;
    }
}