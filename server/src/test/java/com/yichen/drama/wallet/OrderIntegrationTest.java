package com.yichen.drama.wallet;

import com.fasterxml.jackson.databind.JsonNode;
import com.yichen.drama.auth.domain.JwtProvider;
import com.yichen.drama.wallet.config.PayProperties;
import com.yichen.drama.wallet.domain.PaySignature;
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
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 充值下单与支付回调联调：真库跑，加 -Dyc.it.db=true 才执行。
 * 用 98xx 段避开收藏（96xx）与金币（97xx）测试。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
class OrderIntegrationTest {

    private static final long UID = 9802001L;
    private static final long OTHER_UID = 9802002L;

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private JwtProvider jwtProvider;
    @Autowired
    private PayProperties payProps;

    private String token;

    @BeforeEach
    void seed() {
        clean();
        jdbc.update("INSERT INTO app_user (id, phone, nickname, status) VALUES (?, '13900009802', '充值用户', 1)",
                UID);
        jdbc.update("INSERT INTO app_user (id, phone, nickname, status) VALUES (?, '13900009803', '别人', 1)",
                OTHER_UID);
        token = jwtProvider.issueAccess(UID).value();
    }

    @AfterEach
    void cleanup() {
        clean();
        jdbc.update("DELETE FROM app_user WHERE id IN (?, ?)", UID, OTHER_UID);
    }

    private void clean() {
        jdbc.update("DELETE FROM recharge_order WHERE uid IN (?, ?)", UID, OTHER_UID);
        jdbc.update("DELETE FROM coin_flow WHERE uid IN (?, ?)", UID, OTHER_UID);
        jdbc.update("DELETE FROM coin_account WHERE uid IN (?, ?)", UID, OTHER_UID);
    }

    @Test
    @DisplayName("套餐列表公开可读，三档价格与金币对得上")
    void packagesArePublic() {
        JsonNode list = get("/api/v1/orders/packages", null, HttpStatus.OK).path("data");
        assertThat(list).hasSize(3);
        assertThat(list.get(0).path("coins").asLong()).isEqualTo(600);
        assertThat(list.get(0).path("amountCents").asLong()).isEqualTo(600);
        assertThat(list.get(2).path("coins").asLong()).isEqualTo(3000);
    }

    @Test
    @DisplayName("下单要登录，套餐不存在报 10001")
    void createValidates() {
        assertThat(post("/api/v1/orders", null, Map.of("packageId", 1)).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<JsonNode> bad = post("/api/v1/orders", token, Map.of("packageId", 999));
        assertThat(bad.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(bad.getBody().path("code").asInt()).isEqualTo(10001);
    }

    @Test
    @DisplayName("Mock 支付成功后发币一次，重复支付不叠加")
    void mockPayGrantsOnce() {
        JsonNode order = createOrder(1);
        assertThat(order.path("status").asInt()).isZero();
        assertThat(order.path("mockPay").asBoolean()).isTrue();

        JsonNode paid = post("/api/v1/orders/" + order.path("orderNo").asText() + "/mock-pay",
                token, Map.of()).getBody().path("data");
        assertThat(paid.path("status").asInt()).isEqualTo(1);
        assertThat(balance()).isEqualTo(600);

        post("/api/v1/orders/" + order.path("orderNo").asText() + "/mock-pay", token, Map.of());
        assertThat(balance()).isEqualTo(600);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM coin_flow WHERE uid = ? AND biz_type = 'RECHARGE'",
                Integer.class, UID)).isEqualTo(1);
    }

    @Test
    @DisplayName("回调验签：签名错 40005，金额不符 40004，且都不发币")
    void callbackRejectsBadInput() {
        String orderNo = createOrder(1).path("orderNo").asText();

        JsonNode badSign = callback(orderNo, "M1001", 600, "deadbeef", HttpStatus.FORBIDDEN);
        assertThat(badSign.path("code").asInt()).isEqualTo(40005);

        JsonNode badAmount = callback(orderNo, "M1002", 500, null, HttpStatus.BAD_REQUEST);
        assertThat(badAmount.path("code").asInt()).isEqualTo(40004);

        assertThat(balance()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM coin_flow WHERE uid = ?",
                Integer.class, UID)).isZero();
    }

    @Test
    @DisplayName("合法回调发币，重复回调不重复发币")
    void callbackIsIdempotent() {
        String orderNo = createOrder(2).path("orderNo").asText();

        JsonNode first = callback(orderNo, "M2001", 1800, null, HttpStatus.OK);
        assertThat(first.path("status").asInt()).isEqualTo(1);
        assertThat(balance()).isEqualTo(1800);

        callback(orderNo, "M2001", 1800, null, HttpStatus.OK);
        assertThat(balance()).isEqualTo(1800);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM coin_flow WHERE uid = ? AND biz_type = 'RECHARGE'",
                Integer.class, UID)).isEqualTo(1);
    }

    @Test
    @DisplayName("并发重复回调只发一次币")
    void concurrentCallbackGrantsOnce() throws Exception {
        String orderNo = createOrder(3).path("orderNo").asText();
        String sign = PaySignature.sign(payProps.getCallbackSecret(), orderNo, "M3001", 3000);

        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> error = new AtomicReference<>();
        Thread[] threads = new Thread[2];
        for (int i = 0; i < threads.length; i++) {
            threads[i] = new Thread(() -> {
                try {
                    start.await();
                    callbackWithSign(orderNo, "M3001", 3000, sign);
                } catch (Throwable t) {
                    error.set(t);
                }
            });
            threads[i].start();
        }
        start.countDown();
        for (Thread t : threads) {
            t.join(10_000);
        }

        assertThat(error.get()).isNull();
        assertThat(balance()).isEqualTo(3000);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM coin_flow WHERE uid = ? AND biz_type = 'RECHARGE'",
                Integer.class, UID)).isEqualTo(1);
    }

    @Test
    @DisplayName("订单按主人隔离；不存在的单号回调 40002")
    void orderIsolation() {
        String orderNo = createOrder(1).path("orderNo").asText();

        String otherToken = jwtProvider.issueAccess(OTHER_UID).value();
        JsonNode body = get("/api/v1/orders/" + orderNo, otherToken, HttpStatus.NOT_FOUND);
        assertThat(body.path("code").asInt()).isEqualTo(40002);

        assertThat(callback("YC00000000000000000000", "M1", 600, null, HttpStatus.NOT_FOUND)
                .path("code").asInt()).isEqualTo(40002);
    }

    @Test
    @DisplayName("未开通的渠道回调 40006")
    void unsupportedChannel() {
        String orderNo = createOrder(1).path("orderNo").asText();
        Map<String, Object> body = Map.of("orderNo", orderNo, "channelNo", "W1", "amountCents", 600);
        ResponseEntity<JsonNode> resp = post("/api/v1/orders/callback/WXPAY", token, body);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(resp.getBody().path("code").asInt()).isEqualTo(40006);
    }

    @Test
    @DisplayName("支付成功后金币账户与流水同步，余额可查")
    void accountReflectsRecharge() {
        String orderNo = createOrder(1).path("orderNo").asText();
        callback(orderNo, "M9001", 600, null, HttpStatus.OK);

        JsonNode account = get("/api/v1/wallet/account", token, HttpStatus.OK).path("data");
        assertThat(account.path("balance").asLong()).isEqualTo(600);
        assertThat(account.path("totalEarned").asLong()).isEqualTo(600);

        JsonNode flows = get("/api/v1/wallet/flows?page=1&size=20", token, HttpStatus.OK).path("data");
        assertThat(flows.path("total").asLong()).isEqualTo(1);
        assertThat(flows.path("list").get(0).path("bizType").asText()).isEqualTo("RECHARGE");
        assertThat(flows.path("list").get(0).path("amount").asLong()).isEqualTo(600);
    }

    private JsonNode createOrder(int packageId) {
        ResponseEntity<JsonNode> resp = post("/api/v1/orders", token, Map.of("packageId", packageId));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody().path("data");
    }

    private JsonNode callback(String orderNo, String channelNo, long amountCents,
                              String signOverride, HttpStatus expect) {
        String sign = signOverride != null ? signOverride
                : PaySignature.sign(payProps.getCallbackSecret(), orderNo, channelNo, amountCents);
        ResponseEntity<JsonNode> resp = callbackWithSign(orderNo, channelNo, amountCents, sign);
        assertThat(resp.getStatusCode()).isEqualTo(expect);
        return expect.is2xxSuccessful() ? resp.getBody().path("data") : resp.getBody();
    }

    private ResponseEntity<JsonNode> callbackWithSign(String orderNo, String channelNo,
                                                      long amountCents, String sign) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Yc-Sign", sign);
        return http.exchange("/api/v1/orders/callback/MOCK", HttpMethod.POST,
                new HttpEntity<>(Map.of("orderNo", orderNo, "channelNo", channelNo,
                        "amountCents", amountCents), headers), JsonNode.class);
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
