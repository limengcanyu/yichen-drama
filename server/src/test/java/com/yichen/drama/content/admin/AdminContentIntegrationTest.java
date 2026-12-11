package com.yichen.drama.content.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.yichen.drama.admin.domain.AdminRole;
import com.yichen.drama.admin.domain.PasswordHasher;
import com.yichen.drama.admin.entity.AdminUserEntity;
import com.yichen.drama.admin.mapper.AdminUserMapper;
import com.yichen.drama.auth.domain.JwtProvider;
import com.yichen.drama.content.domain.ContentStatus;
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

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 后台建剧到上架下架的真实链路；不依赖对象存储，传片单独在 AdminMediaIntegrationTest。 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P5-02 后台内容管理")
class AdminContentIntegrationTest {

    private static final String TITLE = "自动化测试剧";
    private static final String ADMIN_USERNAME = "yc-test-content-admin";

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AdminUserMapper adminUserMapper;
    @Autowired
    private JwtProvider jwtProvider;

    private long adminId;
    private String token;

    @BeforeEach
    void seed() {
        clean();
        AdminUserEntity admin = new AdminUserEntity();
        admin.setUsername(ADMIN_USERNAME);
        admin.setPasswordHash(PasswordHasher.hash("yc-test-password"));
        admin.setDisplayName("内容测试运营");
        admin.setRole(AdminRole.OPERATOR.name());
        admin.setStatus(1);
        adminUserMapper.insert(admin);
        adminId = admin.getId();
        token = jwtProvider.issueAdmin(adminId, "内容测试运营", AdminRole.OPERATOR.name(), 3600).value();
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
    @DisplayName("建剧默认草稿，后台列表能看到")
    void createIsDraftAndListable() {
        long dramaId = createDrama();
        JsonNode detail = admin(HttpMethod.GET, "/api/v1/admin/dramas/" + dramaId, null).getBody();
        assertThat(detail.at("/data/status").asInt()).isEqualTo(ContentStatus.DRAMA_DRAFT);
        assertThat(detail.at("/data/totalEpisodes").asInt()).isZero();

        JsonNode list = admin(HttpMethod.GET, "/api/v1/admin/dramas?status=0&keyword=" + TITLE, null).getBody();
        assertThat(list.at("/data/total").asInt()).isEqualTo(1);
        assertThat(list.at("/data/list/0/title").asText()).isEqualTo(TITLE);
    }

    @Test
    @DisplayName("没有可播集不能上架")
    void publishRequiresPlayableEpisode() {
        long dramaId = createDrama();
        createEpisode(dramaId, 1, true, null);

        ResponseEntity<JsonNode> resp = admin(HttpMethod.POST, "/api/v1/admin/dramas/" + dramaId + "/publish", null);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getBody().at("/code").asInt()).isEqualTo(60002);
    }

    @Test
    @DisplayName("只有付费集不能上架，补一集免费后可上架并回写总集数")
    void publishRequiresFreeEpisodeThenSucceeds() {
        long dramaId = createDrama();
        long ep1 = createEpisode(dramaId, 1, false, 30L);
        long ep2 = createEpisode(dramaId, 2, false, 30L);
        markReady(ep1);
        markReady(ep2);

        ResponseEntity<JsonNode> blocked = admin(HttpMethod.POST, "/api/v1/admin/dramas/" + dramaId + "/publish", null);
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(blocked.getBody().at("/code").asInt()).isEqualTo(60003);

        ResponseEntity<JsonNode> updated = admin(HttpMethod.PUT, "/api/v1/admin/episodes/" + ep1,
                Map.of("free", true));
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> published = admin(HttpMethod.POST, "/api/v1/admin/dramas/" + dramaId + "/publish", null);
        assertThat(published.getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode detail = admin(HttpMethod.GET, "/api/v1/admin/dramas/" + dramaId, null).getBody();
        assertThat(detail.at("/data/status").asInt()).isEqualTo(ContentStatus.DRAMA_ONLINE);
        assertThat(detail.at("/data/totalEpisodes").asInt()).isEqualTo(2);
        assertThat(detail.at("/data/publishedAt").isNull()).isFalse();

        JsonNode front = publicGet("/api/v1/content/dramas/" + dramaId);
        assertThat(front.at("/code").asInt()).isZero();
    }

    @Test
    @DisplayName("下架后前台详情 404、播放 404，再上架恢复可见")
    void offlineHidesFromFrontAndPlay() {
        long dramaId = createDrama();
        long ep1 = createEpisode(dramaId, 1, true, null);
        markReady(ep1);
        admin(HttpMethod.POST, "/api/v1/admin/dramas/" + dramaId + "/publish", null);

        ResponseEntity<JsonNode> offline = admin(HttpMethod.POST, "/api/v1/admin/dramas/" + dramaId + "/offline", null);
        assertThat(offline.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(http.getForEntity("/api/v1/content/dramas/" + dramaId, JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(http.getForEntity("/api/v1/play/" + dramaId + "/episodes/1", JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        admin(HttpMethod.POST, "/api/v1/admin/dramas/" + dramaId + "/publish", null);
        assertThat(publicGet("/api/v1/content/dramas/" + dramaId).at("/code").asInt()).isZero();
    }

    @Test
    @DisplayName("单集下架只影响该集，恢复后回来")
    void episodeOfflineAndOnline() {
        long dramaId = createDrama();
        long ep1 = createEpisode(dramaId, 1, true, null);
        long ep2 = createEpisode(dramaId, 2, true, null);
        markReady(ep1);
        markReady(ep2);
        admin(HttpMethod.POST, "/api/v1/admin/dramas/" + dramaId + "/publish", null);

        assertThat(admin(HttpMethod.POST, "/api/v1/admin/episodes/" + ep2 + "/offline", null)
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode front = publicGet("/api/v1/content/dramas/" + dramaId);
        List<String> nos = front.at("/data/episodes").findValuesAsText("no");
        assertThat(nos).containsExactly("1");

        assertThat(admin(HttpMethod.POST, "/api/v1/admin/episodes/" + ep2 + "/online", null)
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(publicGet("/api/v1/content/dramas/" + dramaId)
                .at("/data/episodes").findValuesAsText("no")).containsExactly("1", "2");
    }

    @Test
    @DisplayName("同剧集号重复直接拒绝")
    void duplicateEpisodeNo() {
        long dramaId = createDrama();
        createEpisode(dramaId, 1, true, null);

        ResponseEntity<JsonNode> resp = admin(HttpMethod.POST, "/api/v1/admin/dramas/" + dramaId + "/episodes",
                Map.of("no", 1, "free", true));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(resp.getBody().at("/code").asInt()).isEqualTo(60004);
    }

    @Test
    @DisplayName("转码失败的分集能带出失败原因，正常集不带")
    void detailExposesTranscodeError() {
        long dramaId = createDrama();
        long ep1 = createEpisode(dramaId, 1, true, null);
        long ep2 = createEpisode(dramaId, 2, true, null);
        jdbc.update("UPDATE episode SET status = 2 WHERE id = ?", ep1);
        jdbc.update("UPDATE episode SET status = 1 WHERE id = ?", ep2);
        jdbc.update("INSERT INTO transcode_task(drama_id, episode_no, source_key, status, retry_count, error_msg)"
                + " VALUES (?, 1, 'tmp.mp4', 3, 3, 'ffmpeg exit 1')", dramaId);

        JsonNode episodes = admin(HttpMethod.GET, "/api/v1/admin/dramas/" + dramaId, null)
                .getBody().at("/data/episodes");
        assertThat(episodes.get(0).at("/status").asInt()).isEqualTo(2);
        assertThat(episodes.get(0).at("/transcodeError").asText()).isEqualTo("ffmpeg exit 1");
        // 全局 Jackson 配置 non_null，null 字段直接不出现
        assertThat(episodes.get(1).has("transcodeError")).isFalse();
    }

    @Test
    @DisplayName("观众令牌进不了后台内容接口")
    void audienceTokenRejected() {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(jwtProvider.issueAccess(9001L).value());
        ResponseEntity<JsonNode> resp = http.exchange("/api/v1/admin/dramas", HttpMethod.GET,
                new HttpEntity<>(headers), JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("每个写动作都落一条审计日志")
    void auditLogWritten() {
        long dramaId = createDrama();
        admin(HttpMethod.POST, "/api/v1/admin/dramas/" + dramaId + "/episodes",
                Map.of("no", 1, "free", true));

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT action, target_type FROM admin_audit_log WHERE admin_id = ? ORDER BY id", adminId);
        assertThat(rows).extracting(r -> r.get("action"))
                .containsExactly("drama.create", "episode.create");
        assertThat(rows).extracting(r -> r.get("target_type"))
                .containsExactly("drama", "episode");
    }

    private long createDrama() {
        ResponseEntity<JsonNode> resp = admin(HttpMethod.POST, "/api/v1/admin/dramas",
                Map.of("title", TITLE, "subtitle", "自动化", "description", "自动化测试用"));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().at("/data/id").asLong();
    }

    private long createEpisode(long dramaId, int no, boolean free, Long coinPrice) {
        Map<String, Object> body = coinPrice == null
                ? Map.of("no", no, "free", free)
                : Map.of("no", no, "free", free, "coinPrice", coinPrice);
        ResponseEntity<JsonNode> resp = admin(HttpMethod.POST, "/api/v1/admin/dramas/" + dramaId + "/episodes", body);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().at("/data/id").asLong();
    }

    private void markReady(long episodeId) {
        jdbc.update("UPDATE episode SET status = 1, duration_sec = 4 WHERE id = ?", episodeId);
    }

    private ResponseEntity<JsonNode> admin(HttpMethod method, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
    }

    private JsonNode publicGet(String path) {
        return http.getForObject(path, JsonNode.class);
    }
}