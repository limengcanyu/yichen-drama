package com.yichen.drama.wallet.pay;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.wallet.config.AlipayProperties;
import com.yichen.drama.wallet.entity.RechargeOrderEntity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * P19-03 支付宝适配器：用本地 RSA 密钥对验证签名规则、下单参数与通知解析。
 * 没有商户号也能把协议层测到底，这是这一版的核心价值。
 */
@DisplayName("P19-03 支付宝 RSA2 适配器")
class AlipayPayChannelTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String APP_ID = "2021000000000001";
    private static String privatePem;
    private static String publicPem;

    @BeforeAll
    static void keys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        privatePem = pem("PRIVATE KEY", pair.getPrivate().getEncoded());
        publicPem = pem("PUBLIC KEY", pair.getPublic().getEncoded());
    }

    @Test
    @DisplayName("签名串：字典序，跳过 sign / sign_type / 空值")
    void content_shouldSortAndSkip() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("b", "2");
        params.put("a", "1");
        params.put("sign", "xxx");
        params.put("sign_type", "RSA2");
        params.put("blank", "");
        assertThat(AlipaySignature.content(params)).isEqualTo("a=1&b=2");
    }

    @Test
    @DisplayName("签名与验签：改一个字符就验不过")
    void signThenVerify_shouldDetectTamper() {
        String content = "app_id=2021&out_trade_no=YC1";
        String sign = AlipaySignature.sign(privatePem, content);
        assertThat(AlipaySignature.verify(publicPem, content, sign)).isTrue();
        assertThat(AlipaySignature.verify(publicPem, content + "0", sign)).isFalse();
        assertThat(AlipaySignature.verify(publicPem, content, "")).isFalse();
        assertThat(AlipaySignature.verify(publicPem, content, "not-base64")).isFalse();
    }

    @Test
    @DisplayName("下单参数：orderString 用支付宝公钥能验过，biz_content 字段正确")
    void createPayParams_shouldBeVerifiable() throws Exception {
        AlipayPayChannel channel = channel(true);
        RechargeOrderEntity order = order();
        String orderString = channel.createPayParams(order);
        assertThat(orderString).isNotNull().contains("app_id=" + APP_ID)
                .contains("method=alipay.trade.app.pay").contains("sign_type=RSA2");

        Map<String, String> parsed = parseQuery(orderString);
        String sign = parsed.get("sign");
        assertThat(sign).isNotBlank();
        assertThat(AlipaySignature.verify(publicPem, AlipaySignature.content(parsed), sign)).isTrue();

        JsonNode biz = JSON.readTree(parsed.get("biz_content"));
        assertThat(biz.get("out_trade_no").asText()).isEqualTo("YC20261217000123");
        assertThat(biz.get("total_amount").asText()).isEqualTo("6.00");
        assertThat(biz.get("product_code").asText()).isEqualTo("QUICK_MSECURITY_PAY");
    }

    @Test
    @DisplayName("关闭或缺密钥时不下发支付参数")
    void createPayParams_shouldBeNullWhenNotReady() {
        AlipayProperties off = props();
        off.setEnabled(false);
        assertThat(new AlipayPayChannel(off, JSON).createPayParams(order())).isNull();

        AlipayProperties missingKey = props();
        missingKey.setPublicKey("");
        assertThat(new AlipayPayChannel(missingKey, JSON).createPayParams(order())).isNull();
    }

    @Test
    @DisplayName("金额换算：元转分必须是整分，精度超了拒绝")
    void toCents_shouldBeExact() {
        assertThat(AlipayPayChannel.toCents("6.00")).isEqualTo(600);
        assertThat(AlipayPayChannel.toCents("0.01")).isEqualTo(1);
        assertThat(AlipayPayChannel.toCents("18")).isEqualTo(1800);
        assertThatThrownBy(() -> AlipayPayChannel.toCents("6.001"))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> AlipayPayChannel.toCents("abc"))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> AlipayPayChannel.toCents(""))
                .isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("通知解析：合法签名 → 已支付，金额换算成分")
    void parseNotify_shouldParsePaidNotify() {
        Map<String, String> params = notifyParams("6.00", "TRADE_SUCCESS");
        PayNotification n = channel(true).parseNotify(params);
        assertThat(n.orderNo()).isEqualTo("YC20261217000123");
        assertThat(n.channelNo()).isEqualTo("2026121722001400000001");
        assertThat(n.amountCents()).isEqualTo(600);
        assertThat(n.paid()).isTrue();
        assertThat(n.rawStatus()).isEqualTo("TRADE_SUCCESS");
    }

    @Test
    @DisplayName("通知解析：WAIT_BUYER_PAY 不算已支付，但要能解析")
    void parseNotify_shouldMarkUnpaid() {
        PayNotification n = channel(true).parseNotify(notifyParams("6.00", "WAIT_BUYER_PAY"));
        assertThat(n.paid()).isFalse();
    }

    @Test
    @DisplayName("通知解析：改金额 → 验签失败 40005")
    void parseNotify_shouldRejectTamperedAmount() {
        Map<String, String> params = notifyParams("6.00", "TRADE_SUCCESS");
        params.put("total_amount", "0.01");
        assertThatThrownBy(() -> channel(true).parseNotify(params))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).errorCode())
                .isEqualTo(ErrorCode.PAY_SIGNATURE_INVALID);
    }

    @Test
    @DisplayName("通知解析：app_id 不是我们的 → 拒绝")
    void parseNotify_shouldRejectForeignAppId() {
        Map<String, String> params = notifyParams("6.00", "TRADE_SUCCESS");
        params.put("app_id", "2021999999999999");
        params.put("sign", AlipaySignature.sign(privatePem, AlipaySignature.content(params)));
        assertThatThrownBy(() -> channel(true).parseNotify(params))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("app_id");
    }

    private AlipayPayChannel channel(boolean enabled) {
        return new AlipayPayChannel(props(enabled), JSON);
    }

    private static AlipayProperties props() {
        return props(true);
    }

    private static AlipayProperties props(boolean enabled) {
        AlipayProperties props = new AlipayProperties();
        props.setEnabled(enabled);
        props.setAppId(APP_ID);
        props.setPrivateKey(privatePem);
        props.setPublicKey(publicPem);
        props.setNotifyUrl("https://example.com/api/v1/orders/notify/alipay");
        return props;
    }

    private static RechargeOrderEntity order() {
        RechargeOrderEntity order = new RechargeOrderEntity();
        order.setOrderNo("YC20261217000123");
        order.setAmountCents(600L);
        order.setCoins(600L);
        return order;
    }

    private static Map<String, String> notifyParams(String amount, String status) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("app_id", APP_ID);
        params.put("out_trade_no", "YC20261217000123");
        params.put("trade_no", "2026121722001400000001");
        params.put("total_amount", amount);
        params.put("trade_status", status);
        params.put("sign_type", "RSA2");
        params.put("sign", AlipaySignature.sign(privatePem, AlipaySignature.content(params)));
        return params;
    }

    private static Map<String, String> parseQuery(String orderString) {
        Map<String, String> map = new LinkedHashMap<>();
        for (String pair : orderString.split("&")) {
            int i = pair.indexOf('=');
            map.put(URLDecoder.decode(pair.substring(0, i), StandardCharsets.UTF_8),
                    URLDecoder.decode(pair.substring(i + 1), StandardCharsets.UTF_8));
        }
        return map;
    }

    private static String pem(String type, byte[] der) {
        return "-----BEGIN " + type + "-----\n"
                + Base64.getMimeEncoder().encodeToString(der)
                + "\n-----END " + type + "-----";
    }
}