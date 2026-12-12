package com.yichen.drama.content.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.yichen.drama.content.service.ContentQueryService;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 内容查询打到真 MySQL（默认不跑）：
 * ./mvnw test -Dyc.it.db=true -Dtest=ContentQueryIntegrationTest
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=false"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
class ContentQueryIntegrationTest {

    private static final long DRAMA_ONLINE_A = 7001;
    private static final long DRAMA_ONLINE_B = 7002;
    private static final long DRAMA_DRAFT = 7003;

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void seed() {
        // 内容接口是「全表可见」的，断言总数就必须独占这三张表；
        // 手工演示数据放在 scripts/seed_demo.sql，跑完测试重新灌一次即可。
        jdbc.update("DELETE FROM episode");
        jdbc.update("DELETE FROM drama");
        jdbc.update("DELETE FROM category");

        jdbc.update("INSERT INTO category (id, name, sort, status) VALUES (1, '逆袭', 1, 1), (2, '都市', 2, 1)");

        jdbc.update("""
                INSERT INTO drama (id, title, slug, subtitle, category_id, total_episodes, heat, hot_score, status, published_at)
                VALUES (?, '热剧A', 'it-a', '副标题A', 1, 3, 900, 100, 1, '2026-12-01 10:00:00'),
                       (?, '热剧B', 'it-b', '副标题B', 1, 2, 300, 50, 1, '2026-12-05 10:00:00'),
                       (?, '草稿C', 'it-c', '未上线', 2, 1, 0, 0, 0, NULL)
                """, DRAMA_ONLINE_A, DRAMA_ONLINE_B, DRAMA_DRAFT);

        jdbc.update("""
                INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status)
                VALUES (?, 1, '第一集', 90, 1, 0, 1),
                       (?, 2, '第二集', 95, 0, 30, 1),
                       (?, 3, '第三集', 88, 0, 30, 0)
                """, DRAMA_ONLINE_A, DRAMA_ONLINE_A, DRAMA_ONLINE_A);
    }

    @AfterEach
    void cleanup() {
        // 别把测试数据留在本地开发库里
        jdbc.update("DELETE FROM episode");
        jdbc.update("DELETE FROM drama");
        jdbc.update("DELETE FROM category");
    }

    @Test
    @DisplayName("分类按 sort 升序返回")
    void categories_shouldOrderBySort() throws Exception {
        JsonNode data = okData("/api/v1/content/categories");

        assertThat(data.isArray()).isTrue();
        assertThat(data.get(0).get("name").asText()).isEqualTo("逆袭");
        assertThat(data.get(1).get("name").asText()).isEqualTo("都市");
    }

    @Test
    @DisplayName("列表只出上线的剧，默认按热度排序，分页统计正确")
    void listDramas_shouldHideDraftAndSortByHot() throws Exception {
        JsonNode data = okData("/api/v1/content/dramas");

        assertThat(data.get("total").asLong()).isEqualTo(2);
        assertThat(data.get("page").asInt()).isEqualTo(1);
        assertThat(data.get("list").get(0).get("title").asText()).isEqualTo("热剧A");
        assertThat(data.get("list").get(1).get("title").asText()).isEqualTo("热剧B");
    }

    @Test
    @DisplayName("sort=new 按上线时间倒序，只影响顺序不影响数量")
    void listDramas_shouldSortByPublishedAt() throws Exception {
        JsonNode data = okData("/api/v1/content/dramas?sort=new");

        assertThat(data.get("total").asLong()).isEqualTo(2);
        assertThat(data.get("list").get(0).get("title").asText()).isEqualTo("热剧B");
    }

    @Test
    @DisplayName("size 超限被夹到 50 并如实回显")
    void listDramas_shouldClampSize() throws Exception {
        JsonNode data = okData("/api/v1/content/dramas?size=1000");

        assertThat(data.get("size").asInt()).isEqualTo(PageParams.MAX_SIZE);
    }

    @Test
    @DisplayName("详情只返回可播的集，待转码的不出现")
    void dramaDetail_shouldOnlyExposeReadyEpisodes() throws Exception {
        JsonNode data = okData("/api/v1/content/dramas/" + DRAMA_ONLINE_A);

        assertThat(data.get("title").asText()).isEqualTo("热剧A");
        JsonNode episodes = data.get("episodes");
        assertThat(episodes).hasSize(2);
        assertThat(episodes.get(0).get("no").asInt()).isEqualTo(1);
        assertThat(episodes.get(0).get("free").asBoolean()).isTrue();
        assertThat(episodes.get(0).get("locked").asBoolean()).isFalse();
        assertThat(episodes.get(1).get("coinPrice").asLong()).isEqualTo(30L);
        assertThat(episodes.get(1).get("locked").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("匿名看详情时追剧标记恒为 false（登录态才可能是 true）")
    void dramaDetail_shouldMarkFavoritedFalseForAnonymous() throws Exception {
        JsonNode data = okData("/api/v1/content/dramas/" + DRAMA_ONLINE_A);

        assertThat(data.has("favorited")).isTrue();
        assertThat(data.get("favorited").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("草稿剧对公网等同不存在，返回 30001")
    void dramaDetail_shouldHideDraft() throws Exception {
        ResponseEntity<String> resp = http.getForEntity("/api/v1/content/dramas/" + DRAMA_DRAFT, String.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(json.readTree(resp.getBody()).get("code").asInt()).isEqualTo(30001);
    }

    @Test
    @DisplayName("不存在的剧同样 30001，不泄露是否存在")
    void dramaDetail_shouldReturn30001ForMissing() throws Exception {
        ResponseEntity<String> resp = http.getForEntity("/api/v1/content/dramas/99999999", String.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(json.readTree(resp.getBody()).get("code").asInt()).isEqualTo(30001);
    }

    @Test
    @DisplayName("热播榜按 hot_score 降序，名次从 1 连续递增，草稿不进榜")
    void rankings_shouldOrderByHotScoreWithContinuousRank() throws Exception {
        JsonNode data = okData("/api/v1/content/rankings?type=hot");

        assertThat(data.get("type").asText()).isEqualTo("hot");
        assertThat(data.get("title").asText()).isEqualTo("热播榜");
        JsonNode items = data.get("items");
        assertThat(items.size()).isEqualTo(2);
        assertThat(items.get(0).get("rank").asInt()).isEqualTo(1);
        assertThat(items.get(0).get("drama").get("title").asText()).isEqualTo("热剧A");
        assertThat(items.get(1).get("rank").asInt()).isEqualTo(2);
        assertThat(items.get(1).get("drama").get("title").asText()).isEqualTo("热剧B");
    }

    @Test
    @DisplayName("新剧榜按上线时间倒序；非法 type 回落热播榜")
    void rankings_shouldSortNewAndFallbackToHot() throws Exception {
        JsonNode newest = okData("/api/v1/content/rankings?type=new");
        assertThat(newest.get("type").asText()).isEqualTo("new");
        assertThat(newest.get("title").asText()).isEqualTo("新剧榜");
        assertThat(newest.get("items").get(0).get("drama").get("title").asText()).isEqualTo("热剧B");

        JsonNode fallback = okData("/api/v1/content/rankings?type=whatever");
        assertThat(fallback.get("type").asText()).isEqualTo("hot");
    }

    @Test
    @DisplayName("limit 越界被夹到 1–20")
    void rankings_shouldClampLimit() throws Exception {
        assertThat(okData("/api/v1/content/rankings?limit=100").get("items").size()).isEqualTo(2);
        assertThat(okData("/api/v1/content/rankings?limit=1").get("items").size()).isEqualTo(1);
        assertThat(okData("/api/v1/content/rankings?limit=1").get("items").get(0).get("rank").asInt())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("剧场按分类归组，分类内按排序分、名次连续，空分类不出现")
    void theater_shouldGroupByCategoryAndSkipEmpty() throws Exception {
        JsonNode data = okData("/api/v1/content/theater");

        assertThat(data.get("perCategory").asInt()).isEqualTo(ContentQueryService.DEFAULT_THEATER_PER_CATEGORY);
        JsonNode sections = data.get("sections");
        // 「逆袭」有 2 部上线剧；「都市」只有草稿 → 空分类不出现，所以只有 1 个 section
        assertThat(sections.size()).isEqualTo(1);
        JsonNode first = sections.get(0);
        assertThat(first.get("category").get("name").asText()).isEqualTo("逆袭");
        assertThat(first.get("total").asLong()).isEqualTo(2);
        JsonNode dramas = first.get("dramas");
        assertThat(dramas.size()).isEqualTo(2);
        assertThat(dramas.get(0).get("title").asText()).isEqualTo("热剧A");
        assertThat(dramas.get(1).get("title").asText()).isEqualTo("热剧B");
    }

    @Test
    @DisplayName("剧场 perCategory 越界被夹取，且不超过该分类实际数量")
    void theater_shouldClampPerCategory() throws Exception {
        assertThat(okData("/api/v1/content/theater?perCategory=99").get("perCategory").asInt())
                .isEqualTo(ContentQueryService.MAX_THEATER_PER_CATEGORY);

        JsonNode one = okData("/api/v1/content/theater?perCategory=1");
        assertThat(one.get("sections").get(0).get("dramas").size()).isEqualTo(1);
        // 夹取只影响返回条数，total 仍是分类总数
        assertThat(one.get("sections").get(0).get("total").asLong()).isEqualTo(2);
    }

    private JsonNode okData(String url) throws Exception {
        ResponseEntity<String> resp = http.getForEntity(url, String.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = json.readTree(resp.getBody());
        assertThat(body.get("code").asInt()).isZero();
        return body.get("data");
    }
}