package com.yichen.drama.content;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
 * P3-06 剧集搜索集成测试。
 * 依赖演示数据（9301 隐婚 / 9302 重生 / 9303 草稿），排序与分页临时造剧，跑完删干净。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P3-06 剧集搜索")
class SearchIntegrationTest {

    private static final String PREFIX = "搜索验证";
    private static final String SLUG_PREFIX = "test-search-";

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    private JsonNode search(String keyword, int size) {
        ResponseEntity<String> resp = http.getForEntity(
                "/api/v1/content/dramas/search?keyword={kw}&page=1&size={size}", String.class, keyword, size);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return read(resp.getBody()).path("data");
    }

    private JsonNode search(String keyword) {
        return search(keyword, 20);
    }

    private JsonNode read(String body) {
        try {
            return json.readTree(body);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private boolean containsId(JsonNode list, long id) {
        for (JsonNode n : list) {
            if (n.path("id").asLong() == id) return true;
        }
        return false;
    }

    /** 造一部上线剧，只带搜索会用到的列。 */
    private void insertDrama(String slug, String title, String subtitle, int hotScore) {
        jdbc.update("INSERT INTO drama (title, slug, subtitle, description, total_episodes, heat, hot_score, status, published_at) "
                + "VALUES (?, ?, ?, 't', 1, 0, ?, 1, NOW())", title, slug, subtitle, hotScore);
    }

    private void cleanFixtures() {
        jdbc.update("DELETE FROM drama WHERE slug LIKE ?", SLUG_PREFIX + "%");
    }

    /**
     * 搜索用例需要 9301/9302 这两部剧，但同一个库还会被别的集成测试清表
     * （ContentQueryIntegrationTest 就整表删过），不能指望 seed 数据一定在。
     * 每个用例前自己补齐，缺哪部补哪部，已有就只修正标题与副标题。
     */
    @BeforeEach
    void ensureSearchFixtures() {
        ensureDrama(9301L, "隐婚总裁请签字", "落魄千金闪婚顶流");
        ensureDrama(9302L, "重生之我在都市当大佬", "一夜暴富的代价");
    }

    private void ensureDrama(long id, String title, String subtitle) {
        int updated = jdbc.update("UPDATE drama SET title = ?, subtitle = ?, status = 1 WHERE id = ?",
                title, subtitle, id);
        if (updated == 0) {
            jdbc.update("INSERT INTO drama (id, title, slug, subtitle, description, total_episodes, heat, hot_score, status, published_at) "
                    + "VALUES (?, ?, ?, ?, 't', 1, 0, 0, 1, NOW())", id, title, SLUG_PREFIX + "demo-" + id, subtitle);
        }
    }

    @Test
    @DisplayName("剧名命中")
    void matchesTitle() {
        JsonNode data = search("隐婚");
        assertThat(containsId(data.path("list"), 9301L)).isTrue();
        assertThat(data.path("total").asInt()).isGreaterThanOrEqualTo(1);
    }

    @Test
    @DisplayName("副标题也参与匹配")
    void matchesSubtitle() {
        // 「一夜暴富」只出现在 9302 的 subtitle 里
        JsonNode data = search("一夜暴富");
        assertThat(containsId(data.path("list"), 9302L)).isTrue();
    }

    @Test
    @DisplayName("大小写不敏感")
    void caseInsensitive() {
        String original = jdbc.queryForObject("SELECT subtitle FROM drama WHERE id = 9302", String.class);
        jdbc.update("UPDATE drama SET subtitle = 'English Alias Test' WHERE id = 9302");
        try {
            assertThat(containsId(search("english alias").path("list"), 9302L)).isTrue();
            assertThat(containsId(search("ENGLISH ALIAS").path("list"), 9302L)).isTrue();
        } finally {
            jdbc.update("UPDATE drama SET subtitle = ? WHERE id = 9302", original);
        }
    }

    @Test
    @DisplayName("% 被转义，不当通配符")
    void wildcardEscaped() {
        for (String kw : new String[]{"%", "_", "%%"}) {
            JsonNode data = search(kw);
            assertThat(data.path("total").asInt()).as("kw=" + kw).isZero();
            assertThat(data.path("list")).as("kw=" + kw).isEmpty();
        }
    }

    @Test
    @DisplayName("草稿剧搜不到")
    void onlyOnline() {
        JsonNode data = search("未上线试播剧");
        assertThat(containsId(data.path("list"), 9303L)).isFalse();
        assertThat(data.path("total").asInt()).isZero();
    }

    @Test
    @DisplayName("热度高的排前面")
    void sortByHeat() {
        cleanFixtures();
        insertDrama(SLUG_PREFIX + "b", PREFIX + "B", "排序B", 999998);
        insertDrama(SLUG_PREFIX + "a", PREFIX + "A", "排序A", 999999);
        try {
            JsonNode list = search(PREFIX).path("list");
            assertThat(list).hasSize(2);
            assertThat(list.get(0).path("title").asText()).isEqualTo(PREFIX + "A");
            assertThat(list.get(1).path("title").asText()).isEqualTo(PREFIX + "B");
        } finally {
            cleanFixtures();
        }
    }

    @Test
    @DisplayName("空关键词 400")
    void blankKeyword() {
        assertThat(http.getForEntity("/api/v1/content/dramas/search?keyword=", String.class).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        // 空格必须走占位符传参，直接写 %20 会被 RestTemplate 二次编码成字面量 "%20"
        assertThat(http.getForEntity("/api/v1/content/dramas/search?keyword={kw}", String.class, "  ")
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(http.getForEntity("/api/v1/content/dramas/search", String.class).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("超长关键词 400，30 字可用")
    void keywordLengthBound() {
        String tooLong = "剧".repeat(31);
        assertThat(http.getForEntity("/api/v1/content/dramas/search?keyword={kw}", String.class, tooLong)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(http.getForEntity("/api/v1/content/dramas/search?keyword={kw}", String.class, "剧".repeat(30))
                .getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("分页夹取，total 是全量")
    void paging() {
        cleanFixtures();
        insertDrama(SLUG_PREFIX + "p1", PREFIX + "剧1", null, 1);
        insertDrama(SLUG_PREFIX + "p2", PREFIX + "剧2", null, 1);
        insertDrama(SLUG_PREFIX + "p3", PREFIX + "剧3", null, 1);
        try {
            JsonNode data = search(PREFIX, 1);
            assertThat(data.path("size").asInt()).isEqualTo(1);
            assertThat(data.path("list")).hasSize(1);
            assertThat(data.path("total").asInt()).isEqualTo(3);
        } finally {
            cleanFixtures();
        }
    }

    @Test
    @DisplayName("公网可访问")
    void noAuth() {
        assertThat(http.getForEntity("/api/v1/content/dramas/search?keyword={kw}", String.class, "隐婚")
                .getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("/dramas/search 不被当成 id 解析")
    void notParsedAsId() {
        // keyword 缺失时若是落到 /dramas/{dramaId} 上会得到 400 且错误码不同；这里只断言不是 404/500
        ResponseEntity<String> resp = http.getForEntity("/api/v1/content/dramas/search", String.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(read(resp.getBody()).path("code").asInt()).isEqualTo(10001);
    }
}