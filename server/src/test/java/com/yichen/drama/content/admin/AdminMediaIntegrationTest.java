package com.yichen.drama.content.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.yichen.drama.admin.domain.AdminRole;
import com.yichen.drama.admin.domain.PasswordHasher;
import com.yichen.drama.admin.entity.AdminUserEntity;
import com.yichen.drama.admin.mapper.AdminUserMapper;
import com.yichen.drama.auth.domain.JwtProvider;
import com.yichen.drama.content.service.EpisodeStateService;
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

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 封面与源片上传：预签名直传、确认上传、建转码任务、转码回写。需要真实 RustFS。 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@EnabledIfSystemProperty(named = "yc.it.storage", matches = "true")
@DisplayName("P5-02 后台上传与转码串联")
class AdminMediaIntegrationTest {

    private static final String TITLE = "自动化上传测试剧";
    private static final String ADMIN_USERNAME = "yc-test-media-admin";
    private static final byte[] BYTES = new byte[1024];

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AdminUserMapper adminUserMapper;
    @Autowired
    private JwtProvider jwtProvider;
    @Autowired
    private EpisodeStateService episodeStateService;

    private final HttpClient client = HttpClient.newHttpClient();

    private long adminId;
    private String token;

    @BeforeEach
    void seed() {
        clean();
        AdminUserEntity admin = new AdminUserEntity();
        admin.setUsername(ADMIN_USERNAME);
        admin.setPasswordHash(PasswordHasher.hash("yc-test-password"));
        admin.setDisplayName("上传测试运营");
        admin.setRole(AdminRole.OPERATOR.name());
        admin.setStatus(1);
        adminUserMapper.insert(admin);
        adminId = admin.getId();
        token = jwtProvider.issueAdmin(adminId, "上传测试运营", AdminRole.OPERATOR.name(), 3600).value();
    }

    @AfterEach
    void cleanup() {
        clean();
    }

    private void clean() {
        jdbc.update("DELETE FROM transcode_task WHERE drama_id IN (SELECT id FROM drama WHERE title = ?)", TITLE);
        jdbc.update("DELETE FROM episode WHERE drama_id IN (SELECT id FROM drama WHERE title = ?)", TITLE);
        jdbc.update("DELETE FROM drama WHERE title = ?", TITLE);
        jdbc.update("DELETE FROM admin_audit_log WHERE admin_id = ?", adminId == 0 ? -1 : adminId);
        jdbc.update("DELETE FROM admin_user WHERE username = ?", ADMIN_USERNAME);
    }

    @Test
    @DisplayName("源片直传后确认上传：写 source_key、回待转码、建任务，转码后可播")
    void uploadSourceCreatesTaskAndMarksReady() throws Exception {
        long dramaId = createDrama();
        long episodeId = createEpisode(dramaId);

        JsonNode ticket = admin(HttpMethod.POST, "/api/v1/admin/episodes/" + episodeId + "/upload-ticket",
                Map.of("contentType", "video/mp4", "ext", "mp4")).getBody().at("/data");
        String key = ticket.at("/key").asText();
        assertThat(key).startsWith("drama/" + dramaId + "/ep1/src/");

        put(ticket.at("/uploadUrl").asText(), "video/mp4");

        ResponseEntity<JsonNode> uploadedResp = admin(HttpMethod.POST, "/api/v1/admin/episodes/" + episodeId + "/uploaded",
                Map.of("key", key));
        assertThat(uploadedResp.getStatusCode().value()).isEqualTo(200);
        long taskId = uploadedResp.getBody().at("/data/taskId").asLong();
        assertThat(taskId).isPositive();

        Map<String, Object> episode = jdbc.queryForMap(
                "SELECT source_key, status FROM episode WHERE id = ?", episodeId);
        assertThat(episode.get("source_key")).isEqualTo(key);
        assertThat(((Number) episode.get("status")).intValue()).isZero();

        Map<String, Object> task = jdbc.queryForMap(
                "SELECT source_key, status FROM transcode_task WHERE id = ?", taskId);
        assertThat(task.get("source_key")).isEqualTo(key);
        assertThat(((Number) task.get("status")).intValue()).isZero();

        episodeStateService.markReady(dramaId, 1, 4);
        Map<String, Object> ready = jdbc.queryForMap(
                "SELECT status, duration_sec FROM episode WHERE id = ?", episodeId);
        assertThat(((Number) ready.get("status")).intValue()).isEqualTo(1);
        assertThat(((Number) ready.get("duration_sec")).intValue()).isEqualTo(4);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM admin_audit_log WHERE admin_id = ? AND action = 'episode.upload'",
                Integer.class, adminId)).isEqualTo(1);
    }

    @Test
    @DisplayName("封面直传后确认上传，回写 cover_key")
    void uploadCover() throws Exception {
        long dramaId = createDrama();

        JsonNode ticket = admin(HttpMethod.POST, "/api/v1/admin/dramas/" + dramaId + "/cover-ticket",
                Map.of("contentType", "image/jpeg", "ext", "jpg")).getBody().at("/data");
        String key = ticket.at("/key").asText();
        assertThat(key).startsWith("drama/" + dramaId + "/cover/");

        put(ticket.at("/uploadUrl").asText(), "image/jpeg");
        assertThat(admin(HttpMethod.POST, "/api/v1/admin/dramas/" + dramaId + "/cover-uploaded",
                Map.of("key", key)).getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(jdbc.queryForObject("SELECT cover_key FROM drama WHERE id = ?", String.class, dramaId))
                .isEqualTo(key);
    }

    @Test
    @DisplayName("key 与目标不匹配直接拒绝，避免覆盖别人的素材")
    void rejectForeignKey() {
        long dramaId = createDrama();
        long episodeId = createEpisode(dramaId);

        ResponseEntity<JsonNode> resp = admin(HttpMethod.POST, "/api/v1/admin/episodes/" + episodeId + "/uploaded",
                Map.of("key", "drama/999999/ep9/src/evil.mp4"));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getBody().at("/code").asInt()).isEqualTo(10001);
    }

    @Test
    @DisplayName("对象还没传就确认，报 60005")
    void rejectMissingObject() {
        long dramaId = createDrama();
        long episodeId = createEpisode(dramaId);

        ResponseEntity<JsonNode> resp = admin(HttpMethod.POST, "/api/v1/admin/episodes/" + episodeId + "/uploaded",
                Map.of("key", "drama/" + dramaId + "/ep1/src/not-uploaded.mp4"));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getBody().at("/code").asInt()).isEqualTo(60005);
    }

    private void put(String url, String contentType) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", contentType)
                .PUT(HttpRequest.BodyPublishers.ofByteArray(BYTES))
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
    }

    private long createDrama() {
        ResponseEntity<JsonNode> resp = admin(HttpMethod.POST, "/api/v1/admin/dramas", Map.of("title", TITLE));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().at("/data/id").asLong();
    }

    private long createEpisode(long dramaId) {
        ResponseEntity<JsonNode> resp = admin(HttpMethod.POST, "/api/v1/admin/dramas/" + dramaId + "/episodes",
                Map.of("no", 1, "free", true));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().at("/data/id").asLong();
    }

    private ResponseEntity<JsonNode> admin(HttpMethod method, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
    }
}