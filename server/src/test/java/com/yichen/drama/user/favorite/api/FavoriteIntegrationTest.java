package com.yichen.drama.user.favorite.api;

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
 * 追剧收藏联调：真库跑，加 -Dyc.it.db=true 才执行。
 * 用 96xx 段避开演示数据（9301-9303）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
class FavoriteIntegrationTest {

    private static final long DRAMA_ID = 9601L;
    private static final long OFFLINE_ID = 9602L;
    private static final long EXTRA_ID = 9603L;
    private static final long UID = 9601001L;

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private JwtProvider jwtProvider;

    private String token;

    @BeforeEach
    void seed() {
        clean();
        for (Object[] row : new Object[][]{
                {DRAMA_ID, "追剧联调剧", 1}, {OFFLINE_ID, "已下线联调剧", 2}, {EXTRA_ID, "另一部联调剧", 1}}) {
            jdbc.update("""
                    INSERT INTO drama (id, category_id, title, slug, total_episodes, heat, status, created_at, updated_at)
                    VALUES (?, 1, ?, ?, 8, 100, ?, NOW(), NOW())
                    """, row[0], row[1], "fav-" + row[0], row[2]);
        }
        jdbc.update("INSERT INTO app_user (id, phone, nickname, status) VALUES (?, '13900009601', '追剧用户', 1)",
                UID);
        token = jwtProvider.issueAccess(UID).value();
    }

    @AfterEach
    void cleanup() {
        clean();
        jdbc.update("DELETE FROM app_user WHERE id = ?", UID);
    }

    private void clean() {
        jdbc.update("DELETE FROM favorite WHERE uid = ?", UID);
        jdbc.update("DELETE FROM drama WHERE id IN (?, ?, ?)", DRAMA_ID, OFFLINE_ID, EXTRA_ID);
    }

    @Test
    @DisplayName("加追剧后再发一次同值不报错、不重复计数")
    void toggleIsIdempotent() throws Exception {
        JsonNode first = toggle(DRAMA_ID, true, HttpStatus.OK);
        assertThat(first.path("favorited").asBoolean()).isTrue();
        assertThat(first.path("total").asLong()).isEqualTo(1);

        JsonNode again = toggle(DRAMA_ID, true, HttpStatus.OK);
        assertThat(again.path("favorited").asBoolean()).isTrue();
        assertThat(again.path("total").asLong()).isEqualTo(1);

        Integer rows = jdbc.queryForObject(
                "SELECT COUNT(*) FROM favorite WHERE uid = ? AND drama_id = ?", Integer.class, UID, DRAMA_ID);
        assertThat(rows).isEqualTo(1);
    }

    @Test
    @DisplayName("取消追剧后列表为空，重复取消也幂等")
    void removeIsIdempotent() throws Exception {
        toggle(DRAMA_ID, true, HttpStatus.OK);

        JsonNode removed = toggle(DRAMA_ID, false, HttpStatus.OK);
        assertThat(removed.path("favorited").asBoolean()).isFalse();
        assertThat(removed.path("total").asLong()).isZero();

        JsonNode again = toggle(DRAMA_ID, false, HttpStatus.OK);
        assertThat(again.path("total").asLong()).isZero();

        assertThat(get("/api/v1/user/favorites", token, HttpStatus.OK)
                .path("data").path("total").asLong()).isZero();
    }

    @Test
    @DisplayName("取消后再追是用同一行复活，收藏时间保留首次")
    void readdReusesRow() throws Exception {
        toggle(DRAMA_ID, true, HttpStatus.OK);
        Long rowId = jdbc.queryForObject(
                "SELECT id FROM favorite WHERE uid = ? AND drama_id = ?", Long.class, UID, DRAMA_ID);
        String createdAt = jdbc.queryForObject(
                "SELECT created_at FROM favorite WHERE uid = ? AND drama_id = ?", String.class, UID, DRAMA_ID);

        toggle(DRAMA_ID, false, HttpStatus.OK);
        Thread.sleep(1100);
        toggle(DRAMA_ID, true, HttpStatus.OK);

        Long rowIdAgain = jdbc.queryForObject(
                "SELECT id FROM favorite WHERE uid = ? AND drama_id = ?", Long.class, UID, DRAMA_ID);
        String createdAtAgain = jdbc.queryForObject(
                "SELECT created_at FROM favorite WHERE uid = ? AND drama_id = ?", String.class, UID, DRAMA_ID);
        assertThat(rowIdAgain).isEqualTo(rowId);
        assertThat(createdAtAgain).isEqualTo(createdAt);
        assertThat(jdbc.queryForObject(
                "SELECT deleted FROM favorite WHERE id = ?", Integer.class, rowId)).isZero();
    }

    @Test
    @DisplayName("列表带剧信息，且只出在线的剧")
    void listOnlyOnline() throws Exception {
        toggle(DRAMA_ID, true, HttpStatus.OK);
        // 先上线再收藏，收藏后下线：列表里应该消失，但总数同口径一起减
        toggle(EXTRA_ID, true, HttpStatus.OK);
        jdbc.update("UPDATE drama SET status = 2 WHERE id = ?", EXTRA_ID);

        JsonNode data = get("/api/v1/user/favorites?page=1&size=20", token, HttpStatus.OK).path("data");
        assertThat(data.path("total").asLong()).isEqualTo(1);
        JsonNode item = data.path("list").get(0);
        assertThat(item.path("dramaId").asLong()).isEqualTo(DRAMA_ID);
        assertThat(item.path("title").asText()).isEqualTo("追剧联调剧");
        assertThat(item.path("totalEpisodes").asInt()).isEqualTo(8);
        assertThat(item.path("favoritedAt").asLong()).isPositive();
    }

    @Test
    @DisplayName("详情页按登录态回带 favorited 标记")
    void detailCarriesFavorited() throws Exception {
        toggle(DRAMA_ID, true, HttpStatus.OK);

        assertThat(get("/api/v1/content/dramas/" + DRAMA_ID, token, HttpStatus.OK)
                .path("data").path("favorited").asBoolean()).isTrue();
        assertThat(get("/api/v1/content/dramas/" + DRAMA_ID, null, HttpStatus.OK)
                .path("data").path("favorited").asBoolean()).isFalse();

        toggle(DRAMA_ID, false, HttpStatus.OK);
        assertThat(get("/api/v1/content/dramas/" + DRAMA_ID, token, HttpStatus.OK)
                .path("data").path("favorited").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("剧不存在与已下线分别报 30001、30002；取消不校验")
    void addValidatesDrama() throws Exception {
        assertThat(toggle(9699, true, HttpStatus.NOT_FOUND).path("code").asInt()).isEqualTo(30001);
        assertThat(toggle(OFFLINE_ID, true, HttpStatus.CONFLICT).path("code").asInt()).isEqualTo(30002);
        assertThat(toggle(OFFLINE_ID, false, HttpStatus.OK).path("favorited").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("满 500 部再加报 20005")
    void limitReached() throws Exception {
        for (int i = 0; i < 500; i++) {
            jdbc.update("""
                    INSERT INTO favorite (uid, drama_id, deleted, created_at, updated_at)
                    VALUES (?, ?, 0, NOW(), NOW())
                    """, UID, 800000L + i);
        }

        JsonNode body = toggle(DRAMA_ID, true, HttpStatus.CONFLICT);
        assertThat(body.path("code").asInt()).isEqualTo(20005);
        // 上限内重复点亮同一部仍然可以
        assertThat(toggle(DRAMA_ID, false, HttpStatus.OK).path("total").asLong()).isEqualTo(500);
    }

    @Test
    @DisplayName("未登录访问追剧接口一律 401")
    void anonymousRejected() {
        assertThat(post("/api/v1/user/favorites", null,
                Map.of("dramaId", DRAMA_ID, "favorite", true)).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(get("/api/v1/user/favorites", null, HttpStatus.UNAUTHORIZED)
                .path("code").asInt()).isEqualTo(20001);
    }

    @Test
    @DisplayName("缺少 dramaId 报 10001")
    void dramaIdRequired() {
        ResponseEntity<JsonNode> resp = post("/api/v1/user/favorites", token, Map.of("favorite", true));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getBody().path("code").asInt()).isEqualTo(10001);
    }

    private JsonNode toggle(long dramaId, boolean favorite, HttpStatus expect) {
        ResponseEntity<JsonNode> resp = post("/api/v1/user/favorites", token,
                Map.of("dramaId", dramaId, "favorite", favorite));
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
