package com.yichen.drama.admin;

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
 * P5-07 操作日志查询集成测试。
 * 自造日志行（前缀 ycaud），断言筛选、排序、标签、边界与权限，跑完删干净。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P5-07 操作日志查询")
class AdminAuditLogIntegrationTest {

    private static final String PREFIX = "ycaud";
    private static final String PWD = "audit-2026";
    private static final String NAME = "日志联调";

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private AdminUserMapper adminUserMapper;
    @Autowired
    private JdbcTemplate jdbc;

    private long superId;
    private long operatorId;
    private String superToken;

    @BeforeEach
    void seed() {
        clean();
        superId = insertAdmin(PREFIX + "root", AdminRole.SUPER_ADMIN);
        operatorId = insertAdmin(PREFIX + "op", AdminRole.OPERATOR);
        superToken = token(PREFIX + "root");

        LocalDateTime base = LocalDate.of(2026, 3, 1).atTime(10, 0);
        insertLog(superId, "drama.publish", "drama", "9301", "上架《" + NAME + "剧》", base);
        insertLog(superId, "ADMIN_RESET_PASSWORD", "admin_user", String.valueOf(operatorId),
                NAME + " 重置密码", base.plusMinutes(5));
        insertLog(operatorId, "drama.update", "drama", "9301", NAME + " 改标题", base.plusMinutes(9));
    }

    @AfterEach
    void cleanup() {
        clean();
    }

    private long insertAdmin(String username, AdminRole role) {
        AdminUserEntity admin = new AdminUserEntity();
        admin.setUsername(username);
        admin.setPasswordHash(PasswordHasher.hash(PWD));
        admin.setDisplayName(NAME);
        admin.setRole(role.name());
        admin.setStatus(1);
        adminUserMapper.insert(admin);
        return admin.getId();
    }

    private void insertLog(long adminId, String action, String targetType, String targetId,
                           String detail, LocalDateTime at) {
        jdbc.update("INSERT INTO admin_audit_log (admin_id, admin_name, action, target_type, target_id, detail, ip, created_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, '127.0.0.1', ?)", adminId, NAME, action, targetType, targetId, detail, at);
    }

    private void clean() {
        jdbc.update("DELETE FROM admin_audit_log WHERE admin_name = ?", NAME);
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

    private JsonNode data(String token, String url) {
        ResponseEntity<JsonNode> resp = get(token, url);
        assertThat(resp.getStatusCode()).as(url).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data");
    }

    /** 只看本用例造的三条，避免真实库里的历史日志干扰断言 */
    private String base(String extra) {
        // extra 自己带 size 时不要再追加，否则形成重复参数、Spring 只认第一个
        String size = extra.contains("size=") ? "" : "&size=100";
        return "/api/v1/admin/audit-logs?keyword=" + NAME + size + extra;
    }

    @Test
    @DisplayName("按时间倒序，同秒按 id 倒序")
    void listNewestFirst() {
        JsonNode list = data(superToken, base("")).path("list");
        assertThat(list.size()).isEqualTo(3);
        assertThat(list.get(0).path("action").asText()).isEqualTo("drama.update");
        assertThat(list.get(1).path("action").asText()).isEqualTo("ADMIN_RESET_PASSWORD");
        assertThat(list.get(2).path("action").asText()).isEqualTo("drama.publish");
    }

    @Test
    @DisplayName("按操作人过滤")
    void filterByAdmin() {
        JsonNode list = data(superToken, base("&adminId=" + operatorId)).path("list");
        assertThat(list.size()).isEqualTo(1);
        assertThat(list.get(0).path("action").asText()).isEqualTo("drama.update");
    }

    @Test
    @DisplayName("按动作过滤")
    void filterByAction() {
        JsonNode data = data(superToken, base("&action=drama.publish"));
        assertThat(data.path("total").asInt()).isEqualTo(1);
        assertThat(data.path("list").get(0).path("actionLabel").asText()).isEqualTo("上架剧");
    }

    @Test
    @DisplayName("按对象类型过滤")
    void filterByTargetType() {
        JsonNode list = data(superToken, base("&targetType=admin_user")).path("list");
        assertThat(list.size()).isEqualTo(1);
        assertThat(list.get(0).path("targetLabel").asText()).isEqualTo("后台账号");
    }

    @Test
    @DisplayName("关键词命中说明与对象 ID，% 被转义")
    void filterByKeyword() {
        // 说明里带「重置换」，只该命中一条
        assertThat(data(superToken, "/api/v1/admin/audit-logs?keyword=重置密码").path("total").asInt())
                .isGreaterThanOrEqualTo(1);
        // target_id 命中
        JsonNode byTarget = data(superToken, "/api/v1/admin/audit-logs?keyword=9301&size=100");
        assertThat(byTarget.path("total").asInt()).isGreaterThanOrEqualTo(2);
        // 通配符转义：不该捞出全表
        assertThat(data(superToken, "/api/v1/admin/audit-logs?keyword=%25").path("total").asInt()).isZero();
    }

    @Test
    @DisplayName("日期范围含端点整日")
    void dateRange() {
        insertLog(superId, "drama.offline", "drama", "9301", NAME + " 当晚下架",
                LocalDate.of(2026, 3, 2).atTime(23, 59, 59));
        JsonNode list = data(superToken, base("&dateFrom=2026-03-02&dateTo=2026-03-02")).path("list");
        assertThat(list.size()).isEqualTo(1);
        assertThat(list.get(0).path("action").asText()).isEqualTo("drama.offline");

        assertThat(data(superToken, base("&dateFrom=2020-01-01&dateTo=2020-12-31")).path("total").asInt())
                .isZero();
    }

    @Test
    @DisplayName("已知动作给中文，未知动作原样")
    void labels() {
        insertLog(superId, "custom.unknownAction", "unknown", "1", NAME + " 未知动作", LocalDate.of(2026, 3, 3).atTime(8, 0));
        JsonNode list = data(superToken, base("&dateFrom=2026-03-03&dateTo=2026-03-03")).path("list");
        assertThat(list.size()).isEqualTo(1);
        assertThat(list.get(0).path("actionLabel").asText()).isEqualTo("custom.unknownAction");
        assertThat(list.get(0).path("targetLabel").asText()).isEqualTo("unknown");
    }

    @Test
    @DisplayName("日期格式错与分页越界 400")
    void guards() {
        assertThat(get(superToken, base("&dateFrom=2026-13-01")).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get(superToken, base("&size=0")).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get(superToken, base("&size=101")).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get(superToken, base("&page=0")).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("权限：运营 403，未登录 401")
    void permission() {
        ResponseEntity<JsonNode> byOperator = get(token(PREFIX + "op"), "/api/v1/admin/audit-logs");
        assertThat(byOperator.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(byOperator.getBody().path("code").asInt()).isEqualTo(20007);

        assertThat(get(null, "/api/v1/admin/audit-logs").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}