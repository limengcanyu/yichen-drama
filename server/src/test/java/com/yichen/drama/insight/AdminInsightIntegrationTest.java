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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** P5-05 运营只读查询：订单 / 金币流水 / 对账差异与批次。 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P5-05 订单流水与对账差异")
class AdminInsightIntegrationTest {

    private static final String PREFIX = "ycins";
    private static final String SUPER_NAME = PREFIX + "root";
    private static final String OPERATOR_NAME = PREFIX + "op";
    private static final String PWD = "insight-2026";
    /** 刻意用不可能与演示数据撞车的号段 */
    private static final String PHONE_A = "13900008801";
    private static final String PHONE_B = "13900008802";
    private static final String ORDER_NO_A = "YCINS0001";
    private static final String ORDER_NO_B = "YCINS0002";
    private static final String ORDER_NO_C = "YCINS0003";
    private static final LocalDate DIFF_DAY = LocalDate.of(2090, 6, 1);
    private static final LocalDate DIFF_DAY_OLD = LocalDate.of(2090, 5, 31);

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private AdminUserMapper adminUserMapper;
    @Autowired
    private JdbcTemplate jdbc;

    private long uidA;
    private long uidB;
    private String superToken;
    private String operatorToken;

    @BeforeEach
    void seed() {
        cleanAccounts();
        cleanData();

        uidA = insertUser(PHONE_A, "甲");
        uidB = insertUser(PHONE_B, "乙");

        // 订单：A 一笔已支付、一笔待支付；B 一笔已关闭
        insertOrder(ORDER_NO_A, uidA, 1800, 1800, "MOCK", 1, "MOCKINS0001");
        insertOrder(ORDER_NO_B, uidA, 600, 600, "MOCK", 0, null);
        insertOrder(ORDER_NO_C, uidB, 3000, 3000, "ALIPAY", 2, null);

        // 流水：A 充值 +1800、注册赠币 +60、解锁 -30；B 充值 +3000
        insertFlow(uidA, "RECHARGE", ORDER_NO_A, 1800, 1860, "充值 1800 金币");
        insertFlow(uidA, "REGISTER_GIFT", String.valueOf(uidA), 60, 60, "新人礼");
        insertFlow(uidA, "EPISODE_UNLOCK", uidA + ":9501", -30, 1830, "解锁第 1 集");
        insertFlow(uidB, "RECHARGE", ORDER_NO_C, 3000, 3000, "充值 3000 金币");

        // 对账用固定的远期业务日，和真实对账数据（每天 03:10 写昨天）永不撞车
        insertDiff(DIFF_DAY, "ORDER_WITHOUT_COIN", ORDER_NO_A, uidA, 1800, 0, 0);
        insertDiff(DIFF_DAY, "AMOUNT_MISMATCH", ORDER_NO_B, uidA, 600, 300, 1);
        insertDiff(DIFF_DAY_OLD, "BALANCE_MISMATCH", String.valueOf(uidB), uidB, 3000, 2970, 0);
        insertRun(DIFF_DAY, 3, 2, 2, 2);
        insertRun(DIFF_DAY_OLD, 1, 1, 1, 1);

        insertAdmin(SUPER_NAME, AdminRole.SUPER_ADMIN);
        insertAdmin(OPERATOR_NAME, AdminRole.OPERATOR);
        superToken = token(SUPER_NAME);
        operatorToken = token(OPERATOR_NAME);
    }

    @AfterEach
    void cleanup() {
        cleanData();
        cleanAccounts();
    }

    // ---------- 数据准备 ----------

    private long insertUser(String phone, String nickname) {
        jdbc.update("INSERT INTO app_user (phone, nickname, status, deleted) VALUES (?, ?, 1, 0)",
                phone, nickname);
        return jdbc.queryForObject("SELECT id FROM app_user WHERE phone = ?", Long.class, phone);
    }

    private void insertOrder(String orderNo, long uid, long coins, long amountCents, String channel,
                             int status, String channelNo) {
        jdbc.update("""
                        INSERT INTO recharge_order
                            (order_no, uid, package_id, coins, amount_cents, channel, channel_no, status,
                             created_at, paid_at)
                        VALUES (?, ?, 1, ?, ?, ?, ?, ?, NOW(3), ?)
                        """,
                orderNo, uid, coins, amountCents, channel, channelNo, status,
                status == 1 ? java.sql.Timestamp.valueOf(java.time.LocalDateTime.now()) : null);
    }

    private void insertFlow(long uid, String bizType, String bizId, long amount, long balanceAfter, String remark) {
        jdbc.update("""
                        INSERT INTO coin_flow (uid, biz_type, biz_id, amount, balance_after, remark, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, NOW(3))
                        """,
                uid, bizType, bizId, amount, balanceAfter, remark);
    }

    private void insertDiff(LocalDate bizDate, String type, String refKey, long uid,
                            long expected, long actual, int status) {
        jdbc.update("""
                        INSERT INTO reconcile_diff
                            (biz_date, diff_type, ref_key, uid, expected, actual, detail, status)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                java.sql.Date.valueOf(bizDate), type, refKey, uid, expected, actual,
                "测试差异：" + type, status);
    }

    private void insertRun(LocalDate bizDate, int orders, int flows, int accounts, int diffs) {
        jdbc.update("""
                        INSERT INTO reconcile_run
                            (biz_date, orders_checked, flows_checked, accounts_checked, diffs, started_at, finished_at)
                        VALUES (?, ?, ?, ?, ?, NOW(3), NOW(3))
                        """,
                java.sql.Date.valueOf(bizDate), orders, flows, accounts, diffs);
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

    private void cleanData() {
        jdbc.update("DELETE FROM recharge_order WHERE order_no LIKE ?", "YCINS%");
        jdbc.update("DELETE FROM coin_flow WHERE biz_id LIKE ?", "YCINS%");
        jdbc.update("DELETE FROM coin_flow WHERE uid IN (SELECT id FROM app_user WHERE phone IN (?, ?))",
                PHONE_A, PHONE_B);
        jdbc.update("DELETE FROM reconcile_diff WHERE detail LIKE ?", "测试差异：%");
        jdbc.update("DELETE FROM reconcile_run WHERE biz_date IN (?, ?)",
                java.sql.Date.valueOf(DIFF_DAY), java.sql.Date.valueOf(DIFF_DAY_OLD));
        jdbc.update("DELETE FROM app_user WHERE phone IN (?, ?)", PHONE_A, PHONE_B);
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

    private static java.util.List<String> orderNos(JsonNode page) {
        java.util.List<String> nos = new java.util.ArrayList<>();
        page.path("list").forEach(row -> nos.add(row.path("orderNo").asText()));
        return nos;
    }

    // ---------- 用例 ----------

    @Test
    @DisplayName("订单：状态 / 渠道 / 关键字 / 日期筛选都生效")
    void ordersListFilters() {
        // 库里还有 smoke 留下的真实订单，所以断言「包含谁、排除谁」，不假设全局条数
        JsonNode paid = get(superToken, "/api/v1/admin/orders?status=1&page=1&size=100").getBody().path("data");
        assertThat(orderNos(paid)).contains(ORDER_NO_A).doesNotContain(ORDER_NO_B, ORDER_NO_C);

        JsonNode mock = get(superToken, "/api/v1/admin/orders?channel=mock&page=1&size=100").getBody().path("data");
        assertThat(orderNos(mock)).contains(ORDER_NO_A, ORDER_NO_B).doesNotContain(ORDER_NO_C);

        JsonNode byOrderNo = get(superToken, "/api/v1/admin/orders?keyword=" + ORDER_NO_B).getBody().path("data");
        assertThat(byOrderNo.path("total").asInt()).isEqualTo(1);
        assertThat(byOrderNo.path("list").get(0).path("orderNo").asText()).isEqualTo(ORDER_NO_B);

        JsonNode byUid = get(superToken, "/api/v1/admin/orders?keyword=" + uidB).getBody().path("data");
        assertThat(orderNos(byUid)).contains(ORDER_NO_C).doesNotContain(ORDER_NO_A, ORDER_NO_B);
    }

    @Test
    @DisplayName("订单：手机号只给脱敏值，不含全号")
    void ordersMaskPhone() {
        JsonNode row = get(superToken, "/api/v1/admin/orders?keyword=" + ORDER_NO_A)
                .getBody().path("data").path("list").get(0);
        assertThat(row.path("phone").asText()).isEqualTo("139****8801");
        assertThat(row.path("phone").asText()).doesNotContain(PHONE_A);
        assertThat(row.path("amountCents").asLong()).isEqualTo(1800);
        assertThat(row.path("uid").asLong()).isEqualTo(uidA);
    }

    @Test
    @DisplayName("订单：日期范围闭区间，跨天不漏不多")
    void dateRangeBoundaries() {
        LocalDate today = LocalDate.now();
        JsonNode todayOnly = get(superToken, "/api/v1/admin/orders?dateFrom=" + today + "&dateTo=" + today
                + "&size=100").getBody().path("data");
        assertThat(orderNos(todayOnly)).contains(ORDER_NO_A, ORDER_NO_B, ORDER_NO_C);

        // 2020 年以前不可能有订单：范围条件确实是闭区间，不是把整表放过
        JsonNode past = get(superToken, "/api/v1/admin/orders?dateFrom=2020-01-01&dateTo=2020-01-31")
                .getBody().path("data");
        assertThat(past.path("total").asInt()).isZero();
    }

    @Test
    @DisplayName("流水：按 uid / 类型筛选，倒序返回，手机号脱敏")
    void flowsListFilters() {
        JsonNode all = get(superToken, "/api/v1/admin/coin-flows?uid=" + uidA).getBody().path("data");
        // 只含本用例造的三条（uid 是新建的）
        assertThat(all.path("total").asInt()).isEqualTo(3);
        // id 倒序：最后写入的解锁流水在最前
        assertThat(all.path("list").get(0).path("bizType").asText()).isEqualTo("EPISODE_UNLOCK");
        assertThat(all.path("list").get(0).path("amount").asLong()).isEqualTo(-30);
        assertThat(all.path("list").get(0).path("phone").asText()).isEqualTo("139****8801");

        JsonNode gifts = get(superToken, "/api/v1/admin/coin-flows?uid=" + uidA + "&bizType=REGISTER_GIFT")
                .getBody().path("data");
        assertThat(gifts.path("total").asInt()).isEqualTo(1);
        assertThat(gifts.path("list").get(0).path("amount").asLong()).isEqualTo(60);
    }

    @Test
    @DisplayName("对账：差异按日期与状态过滤，类型带中文说明；批次按日期倒序")
    void diffsAndRuns() {
        JsonNode diffs = get(superToken, "/api/v1/admin/reconcile/diffs?bizDate=" + DIFF_DAY)
                .getBody().path("data");
        assertThat(diffs.path("total").asInt()).isEqualTo(2);
        JsonNode first = diffs.path("list").get(0);
        assertThat(first.path("bizDate").asText()).isEqualTo(DIFF_DAY.toString());
        assertThat(first.path("typeLabel").asText()).isNotBlank();

        JsonNode pending = get(superToken,
                "/api/v1/admin/reconcile/diffs?status=0&type=ORDER_WITHOUT_COIN&bizDate=" + DIFF_DAY)
                .getBody().path("data");
        assertThat(pending.path("total").asInt()).isEqualTo(1);
        assertThat(pending.path("list").get(0).path("typeLabel").asText()).isEqualTo("订单已支付但未发币");

        JsonNode runs = get(superToken, "/api/v1/admin/reconcile/runs?limit=2").getBody().path("data");
        assertThat(runs.size()).isEqualTo(2);
        assertThat(runs.get(0).path("bizDate").asText()).isEqualTo(DIFF_DAY.toString());
        assertThat(runs.get(0).path("diffs").asInt()).isEqualTo(2);

        JsonNode capped = get(superToken, "/api/v1/admin/reconcile/runs?limit=999").getBody().path("data");
        assertThat(capped.size()).isLessThanOrEqualTo(30);
    }

    @Test
    @DisplayName("运营账号可读三页数据；未登录一律 401")
    void permission() {
        assertThat(get(operatorToken, "/api/v1/admin/orders").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get(operatorToken, "/api/v1/admin/coin-flows").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get(operatorToken, "/api/v1/admin/reconcile/diffs").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get(operatorToken, "/api/v1/admin/reconcile/runs").getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(get(null, "/api/v1/admin/orders").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(get(null, "/api/v1/admin/coin-flows").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(get(null, "/api/v1/admin/reconcile/diffs").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("分页参数越界直接 400，不做静默兜底")
    void pageGuard() {
        ResponseEntity<JsonNode> resp = get(superToken, "/api/v1/admin/orders?page=0&size=10");
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get(superToken, "/api/v1/admin/orders?page=1&size=101").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }
}