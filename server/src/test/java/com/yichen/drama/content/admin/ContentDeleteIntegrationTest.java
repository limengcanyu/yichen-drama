package com.yichen.drama.content.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.yichen.drama.admin.domain.AdminRole;
import com.yichen.drama.admin.entity.AdminUserEntity;
import com.yichen.drama.admin.mapper.AdminUserMapper;
import com.yichen.drama.admin.domain.PasswordHasher;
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

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P5-08 剧与集的删除：真库跑。
 * ./mvnw test -Dyc.it.db=true -Dtest=ContentDeleteIntegrationTest
 * 剧号 9531 草稿 / 9532 下线 / 9533 上线 / 9534 有人解锁，避开演示数据与其他用例。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=false"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P5-08 剧与集的删除")
class ContentDeleteIntegrationTest {

    private static final long DRAFT = 9531L;
    private static final long OFFLINE = 9532L;
    private static final long ONLINE = 9533L;
    private static final long LOCKED = 9534L;
    private static final long UID = 9531001L;
    private static final String SUPER_NAME = "ycdelroot";
    private static final String SUPER_PWD = "delroot-2026";
    private static final String OPERATOR_NAME = "ycdelop";
    private static final String OPERATOR_PWD = "delop-2026";

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AdminUserMapper adminUserMapper;

    private String superToken;
    private String operatorToken;
    private long superId;
    private long operatorId;

    @BeforeEach
    void seed() {
        clean();
        superId = insertAdmin(SUPER_NAME, SUPER_PWD, AdminRole.SUPER_ADMIN);
        operatorId = insertAdmin(OPERATOR_NAME, OPERATOR_PWD, AdminRole.OPERATOR);
        superToken = token(SUPER_NAME, SUPER_PWD);
        operatorToken = token(OPERATOR_NAME, OPERATOR_PWD);

        jdbc.update("INSERT INTO app_user (id, phone, nickname, status) VALUES (?, '13900009531', '删除用户', 1)", UID);
        seedDrama(DRAFT, "草稿待删剧", "del-draft", 0, null);
        seedDrama(OFFLINE, "下线待删剧", "del-offline", 2, "2026-12-01 10:00:00.000");
        seedDrama(ONLINE, "上线不能删", "del-online", 1, "2026-12-01 10:00:00.000");
        seedDrama(LOCKED, "有人解锁的剧", "del-locked", 2, "2026-12-01 10:00:00.000");

        for (long dramaId : new long[]{DRAFT, OFFLINE, ONLINE, LOCKED}) {
            seedEpisodes(dramaId);
            seedRefs(dramaId);
        }
        // 9534 第 2 集有人解锁
        jdbc.update("""
                INSERT INTO unlock_record (uid, drama_id, episode_id, episode_no, coin_price, created_at)
                VALUES (?, ?, ?, 2, 30, NOW(3))
                """, UID, LOCKED, episodeId(LOCKED, 2));
    }

    @AfterEach
    void cleanup() {
        clean();
        jdbc.update("DELETE FROM admin_audit_log WHERE admin_id IN (?, ?)", superId, operatorId);
        jdbc.update("DELETE FROM admin_user WHERE id IN (?, ?)", superId, operatorId);
    }

    @Test
    @DisplayName("草稿剧删除：剧、集、任务、进度、追剧一起清掉")
    void deletesDraftDrama() {
        ResponseEntity<JsonNode> resp = delete("/api/v1/admin/dramas/" + DRAFT, superToken);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(count("drama", DRAFT)).isZero();
        assertThat(count("episode", DRAFT)).isZero();
        assertThat(count("transcode_task", DRAFT)).isZero();
        assertThat(count("play_record", DRAFT)).isZero();
        // favorite 走全局逻辑删除：行保留 deleted=1，列表与额度都不再算它
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM favorite WHERE drama_id = ? AND deleted = 0",
                Integer.class, DRAFT)).isZero();
    }

    @Test
    @DisplayName("已下线剧可以删除")
    void deletesOfflineDrama() {
        assertThat(delete("/api/v1/admin/dramas/" + OFFLINE, superToken).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(count("drama", OFFLINE)).isZero();
    }

    @Test
    @DisplayName("上线剧拒绝删除，数据一行不动")
    void rejectsOnlineDrama() {
        ResponseEntity<JsonNode> resp = delete("/api/v1/admin/dramas/" + ONLINE, superToken);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(resp.getBody().path("code").asInt()).isEqualTo(60001);
        assertThat(count("drama", ONLINE)).isEqualTo(1);
        assertThat(count("episode", ONLINE)).isEqualTo(2);
    }

    @Test
    @DisplayName("有人解锁过的剧拒绝删除，只能下架")
    void rejectsLockedDrama() {
        ResponseEntity<JsonNode> resp = delete("/api/v1/admin/dramas/" + LOCKED, superToken);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(resp.getBody().path("code").asInt()).isEqualTo(60006);
        assertThat(count("drama", LOCKED)).isEqualTo(1);
    }

    @Test
    @DisplayName("运营角色不能删除，403")
    void operatorForbidden() {
        ResponseEntity<JsonNode> resp = delete("/api/v1/admin/dramas/" + DRAFT, operatorToken);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(resp.getBody().path("code").asInt()).isEqualTo(20007);
        assertThat(count("drama", DRAFT)).isEqualTo(1);
    }

    @Test
    @DisplayName("删单集：任务与进度一起清，total_episodes 回写，集号不重排")
    void deletesEpisodeAndWritesBackTotal() {
        long episodeTwo = episodeId(DRAFT, 2);

        ResponseEntity<JsonNode> resp = delete("/api/v1/admin/episodes/" + episodeTwo, superToken);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM episode WHERE id = ?", Integer.class, episodeTwo))
                .isZero();
        // 剩下第 1 集，集号保持 1，不重排
        assertThat(jdbc.queryForObject(
                "SELECT no FROM episode WHERE drama_id = ?", Integer.class, DRAFT)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT total_episodes FROM drama WHERE id = ?", Integer.class, DRAFT)).isEqualTo(1);
        // 第 2 集的进度清了，第 1 集的还在
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM play_record WHERE episode_id = ?", Integer.class, episodeTwo)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM play_record WHERE drama_id = ?", Integer.class, DRAFT)).isEqualTo(1);
        // 只删了这一集的任务，第 1 集的还在
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM transcode_task WHERE drama_id = ? AND episode_no = 2",
                Integer.class, DRAFT)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM transcode_task WHERE drama_id = ?", Integer.class, DRAFT)).isEqualTo(1);
    }

    @Test
    @DisplayName("上线剧的集不能删")
    void rejectsEpisodeOnOnlineDrama() {
        ResponseEntity<JsonNode> resp = delete("/api/v1/admin/episodes/" + episodeId(ONLINE, 1), superToken);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(resp.getBody().path("code").asInt()).isEqualTo(60001);
    }

    @Test
    @DisplayName("有人解锁的集不能删")
    void rejectsLockedEpisode() {
        ResponseEntity<JsonNode> resp = delete("/api/v1/admin/episodes/" + episodeId(LOCKED, 2), superToken);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(resp.getBody().path("code").asInt()).isEqualTo(60006);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM episode WHERE drama_id = ?",
                Integer.class, LOCKED)).isEqualTo(2);
    }

    @Test
    @DisplayName("删不存在的剧返回 30001")
    void notFound() {
        ResponseEntity<JsonNode> resp = delete("/api/v1/admin/dramas/9599", superToken);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(resp.getBody().path("code").asInt()).isEqualTo(30001);
    }

    private void seedDrama(long id, String title, String slug, int status, String publishedAt) {
        jdbc.update("""
                INSERT INTO drama (id, title, slug, total_episodes, status, published_at, created_at, updated_at)
                VALUES (?, ?, ?, 2, ?, ?, NOW(3), NOW(3))
                """, id, title, slug, status, publishedAt);
    }

    private void seedEpisodes(long dramaId) {
        jdbc.update("""
                INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status, created_at, updated_at)
                VALUES (?, 1, '第1集', 60, 1, 0, 1, NOW(3), NOW(3))
                """, dramaId);
        jdbc.update("""
                INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status, created_at, updated_at)
                VALUES (?, 2, '第2集', 60, 0, 30, 1, NOW(3), NOW(3))
                """, dramaId);
    }

    private void seedRefs(long dramaId) {
        long episodeOne = episodeId(dramaId, 1);
        jdbc.update("""
                INSERT INTO transcode_task (drama_id, episode_no, source_key, status, retry_count, created_at, updated_at)
                VALUES (?, 1, ?, 2, 0, NOW(3), NOW(3))
                """, dramaId, "drama/" + dramaId + "/ep1/src/a.mp4");
        jdbc.update("""
                INSERT INTO transcode_task (drama_id, episode_no, source_key, status, retry_count, created_at, updated_at)
                VALUES (?, 2, ?, 2, 0, NOW(3), NOW(3))
                """, dramaId, "drama/" + dramaId + "/ep2/src/b.mp4");
        jdbc.update("""
                INSERT INTO play_record (uid, drama_id, episode_id, episode_no, position_sec, duration_sec,
                                         finished, created_at, updated_at)
                VALUES (?, ?, ?, 1, 10, 60, 0, NOW(3), NOW(3))
                """, UID, dramaId, episodeOne);
        jdbc.update("""
                INSERT INTO play_record (uid, drama_id, episode_id, episode_no, position_sec, duration_sec,
                                         finished, created_at, updated_at)
                VALUES (?, ?, ?, 2, 5, 60, 0, NOW(3), NOW(3))
                """, UID, dramaId, episodeId(dramaId, 2));
        jdbc.update("""
                INSERT INTO favorite (uid, drama_id, deleted, created_at, updated_at)
                VALUES (?, ?, 0, NOW(3), NOW(3))
                """, UID, dramaId);
    }

    private long episodeId(long dramaId, int no) {
        return jdbc.queryForObject("SELECT id FROM episode WHERE drama_id = ? AND no = ?",
                Long.class, dramaId, no);
    }

    private int count(String table, long dramaId) {
        String column = "drama".equals(table) ? "id" : "drama_id";
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE " + column + " = ?",
                Integer.class, dramaId);
    }

    private long insertAdmin(String username, String password, AdminRole role) {
        AdminUserEntity admin = new AdminUserEntity();
        admin.setUsername(username);
        admin.setPasswordHash(PasswordHasher.hash(password));
        admin.setDisplayName(username);
        admin.setRole(role.name());
        admin.setStatus(1);
        adminUserMapper.insert(admin);
        return admin.getId();
    }

    private String token(String username, String password) {
        ResponseEntity<JsonNode> resp = http.exchange("/api/v1/admin/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("username", username, "password", password), json()), JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data").path("token").asText();
    }

    private ResponseEntity<JsonNode> delete(String path, String token) {
        HttpHeaders headers = json();
        headers.setBearerAuth(token);
        return http.exchange(path, HttpMethod.DELETE, new HttpEntity<>(headers), JsonNode.class);
    }

    private HttpHeaders json() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private void clean() {
        for (long dramaId : new long[]{DRAFT, OFFLINE, ONLINE, LOCKED}) {
            jdbc.update("DELETE FROM play_record WHERE drama_id = ?", dramaId);
            jdbc.update("DELETE FROM favorite WHERE drama_id = ?", dramaId);
            jdbc.update("DELETE FROM unlock_record WHERE drama_id = ?", dramaId);
            jdbc.update("DELETE FROM transcode_task WHERE drama_id = ?", dramaId);
            jdbc.update("DELETE FROM episode WHERE drama_id = ?", dramaId);
            jdbc.update("DELETE FROM drama WHERE id = ?", dramaId);
        }
        jdbc.update("DELETE FROM app_user WHERE id = ?", UID);
    }
}