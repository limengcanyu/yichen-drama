package com.yichen.drama.content;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P15-01 专题只读接口：真库跑。
 * ./mvnw test -Dyc.it.db=true -Dtest=CollectionApiIntegrationTest
 * 剧号 9601–9604、专题 9611–9613，避开演示数据与其他用例。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P15-01 专题只读接口")
class CollectionApiIntegrationTest {

    private static final long DRAMA_A = 9601L;
    private static final long DRAMA_B = 9602L;
    private static final long DRAMA_DRAFT = 9603L;
    private static final long DRAMA_SOLE = 9604L;
    private static final long PUBLISHED = 9611L;
    private static final long DRAFT = 9612L;
    private static final long PUBLISHED_SOLE = 9613L;

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void setUp() {
        clean();
        insertDrama(DRAMA_A, "专题测试一", 1);
        insertDrama(DRAMA_B, "专题测试二", 1);
        insertDrama(DRAMA_DRAFT, "专题测试草稿", 0);
        insertDrama(DRAMA_SOLE, "专题测试独苗", 1);

        insertCollection(PUBLISHED, "先婚后爱", "一纸婚约藏不住", 30, 1);
        insertItem(PUBLISHED, DRAMA_B, 0);
        insertItem(PUBLISHED, DRAMA_A, 10);

        insertCollection(DRAFT, "还没上架的专题", null, 10, 0);
        insertItem(DRAFT, DRAMA_A, 0);

        insertCollection(PUBLISHED_SOLE, "只有一部剧的专题", null, 40, 1);
        insertItem(PUBLISHED_SOLE, DRAMA_SOLE, 0);
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    @Test
    @DisplayName("列表只给上架专题，按 sort 升序，dramaCount 是可见成员数")
    void listOnlyPublished() {
        JsonNode list = list();
        List<Long> ids = ids(list);
        assertThat(ids).contains(PUBLISHED, PUBLISHED_SOLE);
        assertThat(ids).doesNotContain(DRAFT);
        // sort 30 的排在 sort 40 之前
        assertThat(ids.indexOf(PUBLISHED)).isLessThan(ids.indexOf(PUBLISHED_SOLE));

        JsonNode first = list.get(ids.indexOf(PUBLISHED));
        assertThat(first.path("name").asText()).isEqualTo("先婚后爱");
        assertThat(first.path("summary").asText()).isEqualTo("一纸婚约藏不住");
        assertThat(first.path("dramaCount").asInt()).isEqualTo(2);
        // 主视觉取排第一的成员剧，前端拿这个 id 复用剧集封面组件
        assertThat(first.path("coverDramaId").asLong()).isEqualTo(DRAMA_B);
    }

    @Test
    @DisplayName("详情按运营顺序给剧，不按剧 id 排")
    void detailKeepsOrder() {
        JsonNode data = detail(PUBLISHED);
        assertThat(data.path("name").asText()).isEqualTo("先婚后爱");
        List<Long> dramaIds = new ArrayList<>();
        data.path("dramas").forEach(node -> dramaIds.add(node.path("id").asLong()));
        assertThat(dramaIds).containsExactly(DRAMA_B, DRAMA_A);
    }

    @Test
    @DisplayName("成员剧下架后详情过滤掉；成员全下架的专题列表里不出现")
    void offlineMembersFiltered() {
        jdbc.update("UPDATE drama SET status = 2 WHERE id = ?", DRAMA_SOLE);

        assertThat(ids(list())).doesNotContain(PUBLISHED_SOLE);
        JsonNode data = detail(PUBLISHED_SOLE);
        assertThat(data.path("dramas")).isEmpty();
    }

    @Test
    @DisplayName("草稿专题与不存在的专题都返回 30006")
    void draftAndMissingNotFound() {
        ResponseEntity<String> draft = http.getForEntity("/api/v1/content/collections/{id}", String.class, DRAFT);
        assertThat(draft.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(read(draft.getBody()).path("code").asInt()).isEqualTo(30006);

        ResponseEntity<String> missing = http.getForEntity("/api/v1/content/collections/{id}", String.class, 99999999L);
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(read(missing.getBody()).path("code").asInt()).isEqualTo(30006);
    }

    private JsonNode list() {
        ResponseEntity<String> resp = http.getForEntity("/api/v1/content/collections", String.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return read(resp.getBody()).path("data");
    }

    private JsonNode detail(long collectionId) {
        ResponseEntity<String> resp = http.getForEntity("/api/v1/content/collections/{id}", String.class, collectionId);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return read(resp.getBody()).path("data");
    }

    private List<Long> ids(JsonNode list) {
        List<Long> ids = new ArrayList<>();
        list.forEach(node -> ids.add(node.path("id").asLong()));
        return ids;
    }

    private JsonNode read(String body) {
        try {
            return json.readTree(body);
        } catch (Exception e) {
            throw new IllegalStateException("响应不是 JSON：" + body, e);
        }
    }

    private void insertDrama(long id, String title, int status) {
        jdbc.update("""
                INSERT INTO drama (id, title, slug, subtitle, category_id, total_episodes, heat, hot_score, status)
                VALUES (?, ?, ?, ?, NULL, 2, 10, 10, ?)
                """, id, title, "test-collection-" + id, "测试用", status);
    }

    private void insertCollection(long id, String name, String summary, int sort, int status) {
        jdbc.update("""
                INSERT INTO collection (id, name, summary, cover_drama_id, sort, status)
                VALUES (?, ?, ?, NULL, ?, ?)
                """, id, name, summary, sort, status);
    }

    private void insertItem(long collectionId, long dramaId, int sort) {
        jdbc.update("INSERT INTO collection_item (collection_id, drama_id, sort) VALUES (?, ?, ?)",
                collectionId, dramaId, sort);
    }

    private void clean() {
        for (long collectionId : new long[]{PUBLISHED, DRAFT, PUBLISHED_SOLE}) {
            jdbc.update("DELETE FROM collection_item WHERE collection_id = ?", collectionId);
            jdbc.update("DELETE FROM collection WHERE id = ?", collectionId);
        }
        for (long dramaId : new long[]{DRAMA_A, DRAMA_B, DRAMA_DRAFT, DRAMA_SOLE}) {
            jdbc.update("DELETE FROM drama WHERE id = ?", dramaId);
        }
    }
}