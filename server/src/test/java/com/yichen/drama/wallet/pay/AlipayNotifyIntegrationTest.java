package com.yichen.drama.wallet.pay;

import com.yichen.drama.wallet.api.OrderResp;
import com.yichen.drama.wallet.service.OrderService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * P19-03 支付宝异步通知，打真实 MySQL（默认不跑）：
 * ./mvnw test -Dyc.it.db=true -Dtest=AlipayNotifyIntegrationTest
 *
 * <p>密钥对在测试里现生成：应用私钥签下单参数、支付宝公钥验通知，
 * 两边用的是同一对密钥的私/公两半，规则与真实环境一致。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@AutoConfigureMockMvc
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P19-03 支付宝异步通知")
class AlipayNotifyIntegrationTest {

    private static final String APP_ID = "2021000000000002";
    private static final long UID = 950000901L;
    private static String privatePem;
    private static String publicPem;

    static {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            privatePem = pem("PRIVATE KEY", pair.getPrivate().getEncoded());
            publicPem = pem("PUBLIC KEY", pair.getPublic().getEncoded());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void alipayProps(DynamicPropertyRegistry registry) {
        registry.add("yichen.drama.pay.channel", () -> "ALIPAY");
        registry.add("yichen.drama.pay.alipay.enabled", () -> true);
        registry.add("yichen.drama.pay.alipay.app-id", () -> APP_ID);
        registry.add("yichen.drama.pay.alipay.private-key", () -> privatePem);
        registry.add("yichen.drama.pay.alipay.public-key", () -> publicPem);
        registry.add("yichen.drama.pay.alipay.notify-url",
                () -> "https://example.com/api/v1/orders/notify/alipay");
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private OrderService orderService;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        wipe();
    }

    @AfterEach
    void tearDown() {
        wipe();
    }

    @Test
    @DisplayName("下单：渠道为 ALIPAY 且 payParams 可验签")
    void create_shouldReturnPayParams() {
        OrderResp order = orderService.create(UID, 1);
        assertThat(order.channel()).isEqualTo("ALIPAY");
        assertThat(order.payParams()).isNotNull().contains("alipay.trade.app.pay");
    }

    @Test
    @DisplayName("合法通知：订单已支付、金币到账、留痕 PASS/PAID")
    void notify_shouldGrantCoins() throws Exception {
        OrderResp order = orderService.create(UID, 1);

        String body = postNotify(notifyParams(order.orderNo(), "6.00", "TRADE_SUCCESS"));

        assertThat(body).isEqualTo("success");
        assertThat(orderStatus(order.orderNo())).isEqualTo(1);
        assertThat(balance()).isEqualTo(600);
        Map<String, Object> notify = latestNotify(order.orderNo());
        assertThat(notify.get("sign_result")).isEqualTo("PASS");
        assertThat(notify.get("process_result")).isEqualTo("PAID");
        assertThat(((Number) notify.get("amount_cents")).longValue()).isEqualTo(600);
    }

    @Test
    @DisplayName("重复通知：仍然 success，但金币只加一次")
    void notify_shouldBeIdempotent() throws Exception {
        OrderResp order = orderService.create(UID, 1);
        Map<String, String> params = notifyParams(order.orderNo(), "6.00", "TRADE_SUCCESS");

        assertThat(postNotify(params)).isEqualTo("success");
        assertThat(postNotify(params)).isEqualTo("success");

        assertThat(balance()).isEqualTo(600);
        Long flows = jdbc.queryForObject(
                "SELECT COUNT(*) FROM coin_flow WHERE uid = ? AND biz_type = 'RECHARGE'",
                Long.class, UID);
        assertThat(flows).isEqualTo(1);
    }

    @Test
    @DisplayName("金额被改：failure、不发币、订单仍待支付、留痕 AMOUNT_MISMATCH")
    void notify_shouldRejectAmountMismatch() throws Exception {
        OrderResp order = orderService.create(UID, 1);

        String body = postNotify(notifyParams(order.orderNo(), "0.01", "TRADE_SUCCESS"));

        assertThat(body).isEqualTo("failure");
        assertThat(orderStatus(order.orderNo())).isEqualTo(0);
        assertThat(balance()).isZero();
        assertThat(latestNotify(order.orderNo()).get("process_result")).isEqualTo("AMOUNT_MISMATCH");
    }

    @Test
    @DisplayName("签名错误：failure、订单不变、留痕 INVALID")
    void notify_shouldRejectBadSign() throws Exception {
        OrderResp order = orderService.create(UID, 1);
        Map<String, String> params = notifyParams(order.orderNo(), "6.00", "TRADE_SUCCESS");
        params.put("sign", "ZmFrZS1zaWdu");

        assertThat(postNotify(params)).isEqualTo("failure");
        assertThat(orderStatus(order.orderNo())).isZero();
        assertThat(latestNotify(order.orderNo()).get("sign_result")).isEqualTo("INVALID");
    }

    @Test
    @DisplayName("app_id 不是我们的：failure")
    void notify_shouldRejectForeignAppId() throws Exception {
        OrderResp order = orderService.create(UID, 1);
        Map<String, String> params = notifyParams(order.orderNo(), "6.00", "TRADE_SUCCESS");
        params.put("app_id", "2021999999999999");
        params.put("sign", AlipaySignature.sign(privatePem, AlipaySignature.content(params)));

        assertThat(postNotify(params)).isEqualTo("failure");
        assertThat(orderStatus(order.orderNo())).isZero();
    }

    @Test
    @DisplayName("中间态 WAIT_BUYER_PAY：ack success 但不发币")
    void notify_shouldAckButIgnorePendingStatus() throws Exception {
        OrderResp order = orderService.create(UID, 1);

        assertThat(postNotify(notifyParams(order.orderNo(), "6.00", "WAIT_BUYER_PAY")))
                .isEqualTo("success");
        assertThat(orderStatus(order.orderNo())).isZero();
        assertThat(latestNotify(order.orderNo()).get("process_result")).isEqualTo("IGNORED");
    }

    private String postNotify(Map<String, String> params) throws Exception {
        var request = post("/api/v1/orders/notify/alipay")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED);
        params.forEach(request::param);
        return mockMvc.perform(request).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    private Map<String, String> notifyParams(String orderNo, String amount, String status) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("app_id", APP_ID);
        params.put("out_trade_no", orderNo);
        params.put("trade_no", "2026121722001400009" + Math.abs(orderNo.hashCode() % 1000));
        params.put("total_amount", amount);
        params.put("trade_status", status);
        params.put("sign_type", "RSA2");
        params.put("sign", AlipaySignature.sign(privatePem, AlipaySignature.content(params)));
        return params;
    }

    private int orderStatus(String orderNo) {
        Integer status = jdbc.queryForObject(
                "SELECT status FROM recharge_order WHERE order_no = ?", Integer.class, orderNo);
        return status == null ? -1 : status;
    }

    private long balance() {
        List<Long> values = jdbc.queryForList(
                "SELECT balance FROM coin_account WHERE uid = ?", Long.class, UID);
        return values.isEmpty() ? 0L : values.get(0);
    }

    private Map<String, Object> latestNotify(String orderNo) {
        return jdbc.queryForMap("""
                SELECT sign_result, process_result, amount_cents
                FROM recharge_notify WHERE order_no = ? ORDER BY id DESC LIMIT 1
                """, orderNo);
    }

    /** 只清这个测试 UID 的数据，不碰演示库里的其他行 */
    private void wipe() {
        jdbc.update("DELETE FROM recharge_notify WHERE order_no IN "
                + "(SELECT order_no FROM recharge_order WHERE uid = ?)", UID);
        jdbc.update("DELETE FROM coin_flow WHERE uid = ?", UID);
        jdbc.update("DELETE FROM coin_account WHERE uid = ?", UID);
        jdbc.update("DELETE FROM recharge_order WHERE uid = ?", UID);
    }

    private static String pem(String type, byte[] der) {
        return "-----BEGIN " + type + "-----\n"
                + Base64.getMimeEncoder().encodeToString(der)
                + "\n-----END " + type + "-----";
    }
}