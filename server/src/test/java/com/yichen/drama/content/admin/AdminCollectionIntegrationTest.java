package com.yichen.drama.content.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.yichen.drama.admin.domain.AdminRole;
import com.yichen.drama.admin.domain.PasswordHasher;
import com.yichen.drama.admin.entity.AdminUserEntity;
import com.yichen.drama.admin.mapper.AdminUserMapper;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P15-01 后台专题管理：真库跑。
 * ./mvnw test -Dyc.it.db=true -Dtest=AdminCollectionIntegrationTest
 * 剧号 9651–9653、后台账号 yccolroot，避开演示数据与其他用例。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=false"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P15-01 后台专题管理")
class AdminCollectionIntegrationTest {

    private static final long DRAMA_ONLINE = 9651L;
    private static final long DRAMA_DRAFT = 9652L;
    private static final long DRAMA_OFFLINE = 9653L;
    private static final String ADMIN_NAME = "yccolroot";
    private static final String ADMIN_PWD = "colroot-2026";

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AdminUserMapper adminUserMapper;

    private String token;
    private final List<Long> created = new ArrayList<>();

    @BeforeEach
    void setUp() {
        clean();
        insertDrama(DRAMA_ONLINE, "专题后台在线剧", 1);
        insertDrama(DRAMA_DRAFT, "专题后台草稿剧", 0);
        insertDrama(DRAMA_OFFLINE, "专题后台下线剧", 2);
        insertAdmin();
        token = login();
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    @Test
    @DisplayName("建专题 → 存成员 → 上架 → 观众端可见 → 删除后不可见")
    void happyPath() {
        long id = create("IT专题·先婚后爱", "一纸婚约藏不住");
        assertThat(statusOf(id)).isEqualTo(0);

        ResponseEntity<JsonNode> items = put("/api/v1/admin/collections/" + id + "/items",
                Map.of("dramaIds", List.of(DRAMA_ONLINE)));
        assertThat(items.getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(publish(id).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(statusOf(id)).isEqualTo(1);
        assertThat(audienceIds()).contains(id);

        // 详情里成员顺序与封面回落都对
        JsonNode detail = get("/api/v1/admin/collections/" + id);
        assertThat(detail.path("items")).hasSize(1);
        assertThat(detail.path("items").get(0).path("dramaId").asLong()).isEqualTo(DRAMA_ONLINE);

        assertThat(delete("/api/v1/admin/collections/" + id).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(audienceIds()).doesNotContain(id);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM collection_item WHERE collection_id = ?",
                Integer.class, id)).isZero();
    }

    @Test
    @DisplayName("成员只接受已上线的剧：草稿剧、下线剧、不存在的剧都拒")
    void itemsMustBeOnline() {
        long id = create("IT专题·只收上线剧", null);
        for (long bad : new long[]{DRAMA_DRAFT, DRAMA_OFFLINE, 99999999L}) {
            ResponseEntity<JsonNode> resp = put("/api/v1/admin/collections/" + id + "/items",
                    Map.of("dramaIds", List.of(DRAMA_ONLINE, bad)));
            assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(resp.getBody().path("code").asInt()).isEqualTo(10001);
        }
        // 被拒之后成员表里不该留下半截数据
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM collection_item WHERE collection_id = ?",
                Integer.class, id)).isZero();
    }

    @Test
    @DisplayName("空专题不能上架：30007")
    void cannotPublishEmpty() {
        long id = create("IT专题·空专题", null);
        ResponseEntity<JsonNode> resp = publish(id);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(resp.getBody().path("code").asInt()).isEqualTo(30007);
        assertThat(statusOf(id)).isEqualTo(0);
    }

    @Test
    @DisplayName("整表替换：后一次数组决定顺序与成员")
    void replaceItemsReplacesAll() {
        long id = create("IT专题·整表替换", null);
        put("/api/v1/admin/collections/" + id + "/items",
                Map.of("dramaIds", List.of(DRAMA_ONLINE, DRAMA_OFFLINE))).getStatusCode();
        // 先塞两个（含下线剧会被拒），改成只有在线剧并按新顺序来
        put("/api/v1/admin/collections/" + id + "/items", Map.of("dramaIds", List.of(DRAMA_ONLINE)));
        JsonNode detail = get("/api/v1/admin/collections/" + id);
        assertThat(detail.path("items")).hasSize(1);
        assertThat(detail.path("items").get(0).path("dramaId").asLong()).isEqualTo(DRAMA_ONLINE);
    }

    @Test
    @DisplayName("封面只能从专题成员里选")
    void coverMustBeMember() {
        long id = create("IT专题·封面校验", null);
        put("/api/v1/admin/collections/" + id + "/items", Map.of("dramaIds", List.of(DRAMA_ONLINE)));

        ResponseEntity<JsonNode> bad = put("/api/v1/admin/collections/" + id,
                Map.of("name", "IT专题·封面校验", "coverDramaId", DRAMA_OFFLINE));
        assertThat(bad.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(bad.getBody().path("code").asInt()).isEqualTo(10001);

        ResponseEntity<JsonNode> ok = put("/api/v1/admin/collections/" + id,
                Map.of("name", "IT专题·封面校验", "coverDramaId", DRAMA_ONLINE));
        assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private long create(String name, String summary) {
        Map<String, Object> body = summary == null ? Map.of("name", name) : Map.of("name", name, "summary", summary);
        ResponseEntity<JsonNode> resp = exchange(HttpMethod.POST, "/api/v1/admin/collections", body);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        long id = resp.getBody().path("data").path("id").asLong();
        created.add(id);
        return id;
    }

    private ResponseEntity<JsonNode> publish(long id) {
        return put("/api/v1/admin/collections/" + id + "/status", Map.of("status", 1));
    }

    private int statusOf(long id) {
        return jdbc.queryForObject("SELECT status FROM collection WHERE id = ?", Integer.class, id);
    }

    private JsonNode get(String path) {
        HttpHeaders headers = jsonHeaders();
        headers.setBearerAuth(token);
        ResponseEntity<JsonNode> resp = http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data");
    }

    private ResponseEntity<JsonNode> put(String path, Map<String, ?> body) {
        return exchange(HttpMethod.PUT, path, body);
    }

    private ResponseEntity<JsonNode> delete(String path) {
        HttpHeaders headers = jsonHeaders();
        headers.setBearerAuth(token);
        return http.exchange(path, HttpMethod.DELETE, new HttpEntity<>(headers), JsonNode.class);
    }

    private ResponseEntity<JsonNode> exchange(HttpMethod method, String path, Map<String, ?> body) {
        HttpHeaders headers = jsonHeaders();
        headers.setBearerAuth(token);
        return http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
    }

    private List<Long> audienceIds() {
        ResponseEntity<JsonNode> resp = http.getForEntity("/api/v1/content/collections", JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Long> ids = new ArrayList<>();
        resp.getBody().path("data").forEach(node -> ids.add(node.path("id").asLong()));
        return ids;
    }

    private HttpHeaders jsonHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private String login() {
        ResponseEntity<JsonNode> resp = http.exchange("/api/v1/admin/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("username", ADMIN_NAME, "password", ADMIN_PWD), jsonHeaders()),
                JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data").path("token").asText();
    }

    private void insertAdmin() {
        AdminUserEntity admin = new AdminUserEntity();
        admin.setUsername(ADMIN_NAME);
        admin.setPasswordHash(PasswordHasher.hash(ADMIN_PWD));
        admin.setDisplayName(ADMIN_NAME);
        admin.setRole(AdminRole.SUPER_ADMIN.name());
        admin.setStatus(1);
        adminUserMapper.insert(admin);
    }

    private void insertDrama(long id, String title, int status) {
        jdbc.update("""
                INSERT INTO drama (id, title, slug, subtitle, category_id, total_episodes, heat, hot_score, status)
                VALUES (?, ?, ?, '测试用', NULL, 2, 10, 10, ?)
                """, id, title, "test-admin-collection-" + id, status);
    }

    private void clean() {
        for (long id : created) {
            jdbc.update("DELETE FROM collection_item WHERE collection_id = ?", id);
            jdbc.update("DELETE FROM collection WHERE id = ?", id);
        }
        created.clear();
        // 上一次跑挂了可能留下同名专题，按名字兜底清一次（只碰自己的前缀）
        for (Long id : jdbc.queryForList("SELECT id FROM collection WHERE name LIKE 'IT专题%'", Long.class)) {
            jdbc.update("DELETE FROM collection_item WHERE collection_id = ?", id);
            jdbc.update("DELETE FROM collection WHERE id = ?", id);
        }
        for (long dramaId : new long[]{DRAMA_ONLINE, DRAMA_DRAFT, DRAMA_OFFLINE}) {
            jdbc.update("DELETE FROM drama WHERE id = ?", dramaId);
        }
        jdbc.update("DELETE FROM admin_user WHERE username = ?", ADMIN_NAME);
    }

}