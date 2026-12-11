package com.yichen.drama.insight;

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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P5-06 数据看板集成测试。
 * 只读断言：不改业务数据，用独立 SQL 复算今天的指标，与接口返回交叉验证。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P5-06 数据看板")
class AdminDashboardIntegrationTest {

    private static final String PREFIX = "ycdash";
    private static final String PWD = "dash-2026";

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private AdminUserMapper adminUserMapper;
    @Autowired
    private JdbcTemplate jdbc;

    private String superToken;

    @BeforeEach
    void seed() {
        cleanAccounts();
        insertAdmin(PREFIX + "root", AdminRole.SUPER_ADMIN);
        insertAdmin(PREFIX + "op", AdminRole.OPERATOR);
        superToken = token(PREFIX + "root");
    }

    @AfterEach
    void cleanup() {
        cleanAccounts();
    }

    private void insertAdmin(String username, AdminRole role) {
        AdminUserEntity admin = new AdminUserEntity();
        admin.setUsername(username);
        admin.setPasswordHash(PasswordHasher.hash(PWD));
        admin.setDisplayName(username);
        admin.setRole(role.name());
        admin.setStatus(1);
        adminUserMapper.insert(admin);
    }

    private void cleanAccounts() {
        jdbc.update("DELETE FROM admin_user WHERE username LIKE ?", PREFIX + "%");
    }

    private String token(String username) {
        ResponseEntity<JsonNode> resp = http.exchange("/api/v1/admin/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("username", username, "password", PWD), json()), JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data").path("token").asText();
    }

    private HttpHeaders json() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private ResponseEntity<JsonNode> get(String token, String url) {
        HttpHeaders headers = json();
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return http.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    // ---------- 用例 ----------

    @Test
    @DisplayName("序列：days=7 返回 7 个连续日期，最后一点是今天")
    void seriesShape() {
        JsonNode data = get(superToken, "/api/v1/admin/dashboard?days=7").getBody().path("data");
        JsonNode series = data.path("series");
        assertThat(series.size()).isEqualTo(7);
        LocalDate today = LocalDate.now();
        assertThat(series.get(6).path("date").asText()).isEqualTo(today.toString());
        assertThat(series.get(0).path("date").asText()).isEqualTo(today.minusDays(6).toString());
        for (int i = 1; i < 7; i++) {
            LocalDate prev = LocalDate.parse(series.get(i - 1).path("date").asText());
            LocalDate cur = LocalDate.parse(series.get(i).path("date").asText());
            assertThat(cur).isEqualTo(prev.plusDays(1));
        }
    }

    @Test
    @DisplayName("摘要：今日指标与独立 SQL 统计一致")
    void summaryMatchesSql() {
        LocalDateTime from = LocalDate.now().atStartOfDay();
        LocalDateTime to = from.plusDays(1);

        long revenue = jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount_cents),0) FROM recharge_order WHERE status=1 AND paid_at >= ? AND paid_at < ?",
                Long.class, from, to);
        long orders = jdbc.queryForObject(
                "SELECT COUNT(*) FROM recharge_order WHERE status=1 AND paid_at >= ? AND paid_at < ?",
                Long.class, from, to);
        long unlocks = jdbc.queryForObject(
                "SELECT COUNT(*) FROM unlock_record WHERE created_at >= ? AND created_at < ?",
                Long.class, from, to);
        long users = jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_user WHERE created_at >= ? AND created_at < ?",
                Long.class, from, to);
        // P3-07 起播放指标来自 play_log：一行 = 一次播放会话
        long plays = jdbc.queryForObject(
                "SELECT COUNT(*) FROM play_log WHERE started_at >= ? AND started_at < ?",
                Long.class, from, to);
        long finishes = jdbc.queryForObject(
                "SELECT COALESCE(SUM(finished),0) FROM play_log WHERE started_at >= ? AND started_at < ?",
                Long.class, from, to);
        long episodes = jdbc.queryForObject(
                "SELECT COUNT(*) FROM (SELECT DISTINCT uid, episode_id FROM play_log "
                        + "WHERE started_at >= ? AND started_at < ?) t",
                Long.class, from, to);

        JsonNode summary = get(superToken, "/api/v1/admin/dashboard?days=7").getBody().path("data").path("summary");
        assertThat(summary.path("date").asText()).isEqualTo(LocalDate.now().toString());
        assertThat(summary.path("revenueCents").asLong()).isEqualTo(revenue);
        assertThat(summary.path("paidOrders").asLong()).isEqualTo(orders);
        assertThat(summary.path("unlocks").asLong()).isEqualTo(unlocks);
        assertThat(summary.path("newUsers").asLong()).isEqualTo(users);
        assertThat(summary.path("plays").asLong()).isEqualTo(plays);
        assertThat(summary.path("finishes").asLong()).isEqualTo(finishes);
        assertThat(summary.path("episodes").asLong()).isEqualTo(episodes);
        double expectedRate = plays == 0 ? 0d : Math.round(finishes * 1000.0 / plays) / 1000.0;
        assertThat(summary.path("finishRate").asDouble()).isEqualTo(expectedRate);
    }

    @Test
    @DisplayName("序列最后一点与今日摘要一致，不会两套口径")
    void seriesLastEqualsSummary() {
        JsonNode data = get(superToken, "/api/v1/admin/dashboard?days=14").getBody().path("data");
        JsonNode summary = data.path("summary");
        JsonNode last = data.path("series").get(13);
        assertThat(last.path("date").asText()).isEqualTo(summary.path("date").asText());
        for (String field : new String[]{"revenueCents", "paidOrders", "unlocks", "newUsers", "plays",
                "finishes", "episodes"}) {
            assertThat(last.path(field).asLong()).isEqualTo(summary.path(field).asLong());
        }
    }

    @Test
    @DisplayName("完播率：播放为 0 给 0，否则三位小数且在 0–1 之间")
    void finishRateRule() {
        JsonNode summary = get(superToken, "/api/v1/admin/dashboard?days=1").getBody().path("data").path("summary");
        long plays = summary.path("plays").asLong();
        double rate = summary.path("finishRate").asDouble();
        if (plays == 0) {
            assertThat(rate).isEqualTo(0d);
        } else {
            assertThat(rate).isBetween(0d, 1d);
            long finishes = summary.path("finishes").asLong();
            assertThat(rate).isEqualTo(Math.round(finishes * 1000.0 / plays) / 1000.0);
        }
    }

    @Test
    @DisplayName("热剧榜：最多 5 条、按播放倒序、字段齐全")
    void topDramasShape() {
        JsonNode list = get(superToken, "/api/v1/admin/dashboard?days=30").getBody().path("data").path("topDramas");
        assertThat(list.size()).isLessThanOrEqualTo(5);
        long prev = Long.MAX_VALUE;
        for (JsonNode row : list) {
            assertThat(row.path("dramaId").asLong()).isPositive();
            assertThat(row.path("title").asText()).isNotBlank();
            assertThat(row.path("plays").asLong()).isPositive();
            assertThat(row.path("finishes").asLong()).isNotNegative();
            assertThat(row.path("episodes").asLong()).isNotNegative();
            assertThat(row.path("unlocks").asLong()).isNotNegative();
            assertThat(row.path("plays").asLong()).isLessThanOrEqualTo(prev);
            prev = row.path("plays").asLong();
        }
    }

    @Test
    @DisplayName("days 越界 400，边界值正常")
    void daysBounds() {
        assertThat(get(superToken, "/api/v1/admin/dashboard?days=0").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get(superToken, "/api/v1/admin/dashboard?days=31").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode one = get(superToken, "/api/v1/admin/dashboard?days=1").getBody().path("data");
        assertThat(one.path("series").size()).isEqualTo(1);
        JsonNode max = get(superToken, "/api/v1/admin/dashboard?days=30").getBody().path("data");
        assertThat(max.path("series").size()).isEqualTo(30);
    }

    @Test
    @DisplayName("权限：运营可看，未登录 401，缺省 days 为 7")
    void permission() {
        String operator = token(PREFIX + "op");
        JsonNode data = get(operator, "/api/v1/admin/dashboard").getBody().path("data");
        assertThat(data.path("series").size()).isEqualTo(7);
        assertThat(get(null, "/api/v1/admin/dashboard").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}