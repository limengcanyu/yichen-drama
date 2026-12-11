package com.yichen.drama.wallet;

import com.fasterxml.jackson.databind.JsonNode;
import com.yichen.drama.auth.domain.JwtProvider;
import com.yichen.drama.wallet.config.PayProperties;
import com.yichen.drama.wallet.domain.PaySignature;
import com.yichen.drama.wallet.service.OrderExpireJob;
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

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 订单超时关单：真库跑，加 -Dyc.it.db=true 才执行。
 * 定时任务在本类里关掉（expire-job-enabled=false），改由测试显式调用，避免每分钟自动跑干扰断言。
 * 用 9812 段避开订单（9802）、收藏（96xx）与金币（97xx）测试。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false",
                "yichen.drama.pay.expire-job-enabled=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
class OrderExpireIntegrationTest {

    private static final long UID = 9812001L;
    private static final long TTL_MILLIS = 15 * 60 * 1000L;

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private JwtProvider jwtProvider;
    @Autowired
    private PayProperties payProps;
    @Autowired
    private OrderExpireJob expireJob;

    private String token;

    @BeforeEach
    void seed() {
        clean();
        // 先把库里所有已过期的待支付单清掉，保证 job 的影响行数可精确断言
        while (expireJob.closeExpired() >= 200) {
            // 一批 200，积压多时继续清
        }
        jdbc.update("INSERT INTO app_user (id, phone, nickname, status) VALUES (?, '13900009812', '超时用户', 1)",
                UID);
        token = jwtProvider.issueAccess(UID).value();
    }

    @AfterEach
    void cleanup() {
        clean();
        jdbc.update("DELETE FROM app_user WHERE id = ?", UID);
    }

    private void clean() {
        jdbc.update("DELETE FROM recharge_order WHERE uid = ?", UID);
        jdbc.update("DELETE FROM coin_flow WHERE uid = ?", UID);
        jdbc.update("DELETE FROM coin_account WHERE uid = ?", UID);
    }

    @Test
    @DisplayName("下单带支付截止时间，默认 15 分钟")
    void createSetsExpireAt() {
        JsonNode order = createOrder(1);
        long createdAt = order.path("createdAt").asLong();
        long expireAt = order.path("expireAt").asLong();
        assertThat(createdAt).isPositive();
        assertThat(expireAt - createdAt).isBetween(TTL_MILLIS - 5_000, TTL_MILLIS + 5_000);
        assertThat(payProps.ttlMinutes()).isEqualTo(15);
    }

    @Test
    @DisplayName("未过期时 Mock 支付正常发币")
    void payBeforeExpire() {
        JsonNode order = createOrder(1);
        assertThat(order.path("expireAt").asLong()).isPositive();

        JsonNode paid = post("/api/v1/orders/" + order.path("orderNo").asText() + "/mock-pay",
                token, Map.of()).getBody().path("data");
        assertThat(paid.path("status").asInt()).isEqualTo(1);
        assertThat(balance()).isEqualTo(600);
    }

    @Test
    @DisplayName("过期后 Mock 支付报 40007，订单变已关闭")
    void payAfterExpire() {
        String orderNo = createOrder(1).path("orderNo").asText();
        expireNow(orderNo);

        ResponseEntity<JsonNode> resp = post("/api/v1/orders/" + orderNo + "/mock-pay", token, Map.of());
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getBody().path("code").asInt()).isEqualTo(40007);
        assertThat(status(orderNo)).isEqualTo(2);
        assertThat(balance()).isZero();
    }

    @Test
    @DisplayName("过期后查单惰性关单，返回已关闭且仍是 200")
    void getClosesLazily() {
        String orderNo = createOrder(2).path("orderNo").asText();
        expireNow(orderNo);

        JsonNode data = get("/api/v1/orders/" + orderNo, token, HttpStatus.OK).path("data");
        assertThat(data.path("status").asInt()).isEqualTo(2);
        assertThat(status(orderNo)).isEqualTo(2);
    }

    @Test
    @DisplayName("关单后渠道迟到回调照常发币，订单回已支付且只发一次")
    void lateCallbackStillGrants() {
        String orderNo = createOrder(1).path("orderNo").asText();
        expireNow(orderNo);
        expireJob.closeExpired();
        assertThat(status(orderNo)).isEqualTo(2);

        JsonNode first = callback(orderNo, 600);
        assertThat(first.path("status").asInt()).isEqualTo(1);
        assertThat(balance()).isEqualTo(600);

        callback(orderNo, 600);
        assertThat(balance()).isEqualTo(600);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM coin_flow WHERE uid = ? AND biz_type = 'RECHARGE'",
                Integer.class, UID)).isEqualTo(1);
    }

    @Test
    @DisplayName("定时任务批量关过期单，未过期的与已关闭的不动")
    void closeJobBulk() {
        String expiredA = createOrder(1).path("orderNo").asText();
        String expiredB = createOrder(2).path("orderNo").asText();
        String alive = createOrder(3).path("orderNo").asText();
        expireNow(expiredA);
        expireNow(expiredB);

        assertThat(expireJob.closeExpired()).isEqualTo(2);
        assertThat(status(expiredA)).isEqualTo(2);
        assertThat(status(expiredB)).isEqualTo(2);
        assertThat(status(alive)).isZero();

        assertThat(expireJob.closeExpired()).isZero();
        assertThat(status(alive)).isZero();
    }

    @Test
    @DisplayName("历史单 expire_at 为空视为不过期，任务不会误关")
    void nullExpireNeverClosed() {
        String orderNo = createOrder(1).path("orderNo").asText();
        jdbc.update("UPDATE recharge_order SET expire_at = NULL WHERE order_no = ?", orderNo);

        expireJob.closeExpired();
        assertThat(status(orderNo)).isZero();
    }

    private JsonNode createOrder(int packageId) {
        ResponseEntity<JsonNode> resp = post("/api/v1/orders", token, Map.of("packageId", packageId));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data");
    }

    private JsonNode callback(String orderNo, long amountCents) {
        String sign = PaySignature.sign(payProps.getCallbackSecret(), orderNo, "M9812001", amountCents);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Yc-Sign", sign);
        ResponseEntity<JsonNode> resp = http.exchange("/api/v1/orders/callback/MOCK", HttpMethod.POST,
                new HttpEntity<>(Map.of("orderNo", orderNo, "channelNo", "M9812001",
                        "amountCents", amountCents), headers), JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data");
    }

    private void expireNow(String orderNo) {
        jdbc.update("UPDATE recharge_order SET expire_at = DATE_SUB(NOW(3), INTERVAL 1 MINUTE) "
                + "WHERE order_no = ?", orderNo);
    }

    private int status(String orderNo) {
        return jdbc.queryForObject("SELECT status FROM recharge_order WHERE order_no = ?",
                Integer.class, orderNo);
    }

    private long balance() {
        List<Long> rows = jdbc.queryForList("SELECT balance FROM coin_account WHERE uid = ?",
                Long.class, UID);
        return rows.isEmpty() ? 0L : rows.get(0);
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