package com.yichen.drama.tracking;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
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

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P16-01 专题埋点采集。
 *
 * 只验「能落库、落对列、白名单没放宽」这三件事——聚合是 P16-02 的事，
 * 所以这里不建剧、不建专题，用一个大号 collection_id 隔离，跑完按它清干净。
 * 埋点是旁路，不该因为专题不存在就拒收（D-88），这也顺带被这组用例固定下来。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P16-01 专题埋点采集")
class CollectionEventIntegrationTest {

    /** 故意用一个不存在的专题 ID：埋点不该校验专题是否存在。 */
    private static final long CID = 999_401L;
    /** 同理，用一个不存在的剧 ID，避免和演示数据的 9301 撞在一起。 */
    private static final long DRAMA = 999_301L;

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM app_event WHERE collection_id = ?", CID);
        jdbc.update("DELETE FROM app_event WHERE drama_id = ?", DRAMA);
    }

    @Test
    @DisplayName("三个专题事件都能落库，collection_id 与 page 各自的列都对")
    void recordsCollectionEvents() {
        assertThat(post(Map.of("name", "collection_show", "collectionId", CID, "page", "home"))
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(post(Map.of("name", "collection_view", "collectionId", CID, "page", "collection"))
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(post(Map.of("name", "collection_click", "collectionId", CID,
                "dramaId", DRAMA, "page", "collection")).getStatusCode()).isEqualTo(HttpStatus.OK);

        Integer total = jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_event WHERE collection_id = ?", Integer.class, CID);
        assertThat(total).isEqualTo(3);

        Map<String, Object> click = jdbc.queryForMap("""
                SELECT name, drama_id, episode_no, page, uid FROM app_event
                WHERE collection_id = ? AND name = 'collection_click'
                """, CID);
        // JDBC 对 BIGINT UNSIGNED 给的是 Integer，按 long 比，别让类型把断言绊住
        assertThat(((Number) click.get("drama_id")).longValue()).isEqualTo(DRAMA);
        assertThat(click.get("page")).isEqualTo("collection");
        // 未登录也收，uid 落 0，聚合时再排除（与 P10-02 同口径）
        assertThat(((Number) click.get("uid")).longValue()).isZero();
    }

    @Test
    @DisplayName("不传 collectionId 时落 0，不报错")
    void missingCollectionIdFallsBackToZero() {
        assertThat(post(Map.of("name", "detail_view", "dramaId", DRAMA, "page", "detail"))
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        Integer zero = jdbc.queryForObject("""
                SELECT COUNT(*) FROM app_event
                WHERE name = 'detail_view' AND drama_id = ? AND collection_id = 0
                """, Integer.class, DRAMA);
        assertThat(zero).isEqualTo(1);
    }

    @Test
    @DisplayName("白名单没被放宽：相似名字照样 400 且不落库")
    void rejectsLookalikeName() {
        assertThat(post(Map.of("name", "collection_hover", "collectionId", CID))
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_event WHERE collection_id = ?", Integer.class, CID);
        assertThat(count).isZero();
    }

    @Test
    @DisplayName("collectionId 为负被参数校验拦下")
    void rejectsNegativeCollectionId() {
        assertThat(post(Map.of("name", "collection_view", "collectionId", -1))
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private ResponseEntity<JsonNode> post(Map<String, Object> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange("/api/v1/events", HttpMethod.POST,
                new HttpEntity<>(new HashMap<>(body), headers), JsonNode.class);
    }
}