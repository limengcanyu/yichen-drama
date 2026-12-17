package com.yichen.drama.wallet.pay;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.wallet.config.AlipayProperties;
import com.yichen.drama.wallet.entity.RechargeOrderEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 支付宝 App 支付适配器（P19-03）。
 *
 * <p>没有商户号时这里只做协议层：下单生成 {@code alipay.trade.app.pay} 的 orderString、
 * 异步通知按 RSA2 验签并解析。两条路径都能用本地密钥对完整验证，拿到沙箱 appId 只换配置。
 *
 * <p>不引官方 SDK：只用签名与验签两个函数，参数排序规则写在 {@link AlipaySignature} 里更好审。
 */
@Component
public class AlipayPayChannel implements PayChannel {

    public static final String CODE = "ALIPAY";
    private static final Logger log = LoggerFactory.getLogger(AlipayPayChannel.class);
    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final AlipayProperties props;
    private final ObjectMapper json;

    public AlipayPayChannel(AlipayProperties props, ObjectMapper json) {
        this.props = props;
        this.json = json;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public boolean enabled() {
        return props.ready();
    }

    @Override
    public String createPayParams(RechargeOrderEntity order) {
        if (!enabled()) {
            return null;
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("app_id", props.getAppId());
        params.put("method", "alipay.trade.app.pay");
        params.put("format", "JSON");
        params.put("charset", "utf-8");
        params.put("sign_type", "RSA2");
        params.put("timestamp", LocalDateTime.now(ZONE).format(TIMESTAMP));
        params.put("version", "1.0");
        if (!props.getNotifyUrl().isBlank()) {
            params.put("notify_url", props.getNotifyUrl());
        }
        params.put("biz_content", bizContent(order));
        params.put("sign", AlipaySignature.sign(props.getPrivateKey(), AlipaySignature.content(params)));
        // 客户端 SDK 直接吃这个串：k=v&k=v，值做 URL 编码
        return params.entrySet().stream()
                .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                .collect(Collectors.joining("&"));
    }

    @Override
    public PayNotification parseNotify(Map<String, String> params) {
        if (params == null || params.isEmpty()) {
            throw new BizException(ErrorCode.PAY_SIGNATURE_INVALID, "通知参数为空");
        }
        String sign = params.get("sign");
        if (!AlipaySignature.verify(props.getPublicKey(), AlipaySignature.content(params), sign)) {
            throw new BizException(ErrorCode.PAY_SIGNATURE_INVALID);
        }
        // 验签通过只说明「是支付宝发的」，还要确认发给的是我们这个应用
        String appId = params.get("app_id");
        if (appId != null && !appId.equals(props.getAppId())) {
            throw new BizException(ErrorCode.PAY_SIGNATURE_INVALID, "通知 app_id 与配置不一致");
        }
        String orderNo = params.get("out_trade_no");
        if (orderNo == null || orderNo.isBlank()) {
            throw new BizException(ErrorCode.PAY_SIGNATURE_INVALID, "通知缺少 out_trade_no");
        }
        String status = params.getOrDefault("trade_status", "");
        boolean paid = "TRADE_SUCCESS".equals(status) || "TRADE_FINISHED".equals(status);
        return new PayNotification(orderNo, params.getOrDefault("trade_no", ""),
                toCents(params.get("total_amount")), paid, status);
    }

    /** 元（两位小数字符串）→ 分；精度超过分一律拒绝，不用 double */
    static long toCents(String totalAmount) {
        if (totalAmount == null || totalAmount.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "通知缺少 total_amount");
        }
        try {
            BigDecimal cents = new BigDecimal(totalAmount.trim()).movePointRight(2);
            if (cents.stripTrailingZeros().scale() > 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "金额精度超过分：" + totalAmount);
            }
            return cents.longValueExact();
        } catch (NumberFormatException | ArithmeticException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "金额格式不正确：" + totalAmount);
        }
    }

    private String bizContent(RechargeOrderEntity order) {
        Map<String, Object> biz = new LinkedHashMap<>();
        biz.put("out_trade_no", order.getOrderNo());
        biz.put("total_amount", BigDecimal.valueOf(order.getAmountCents())
                .movePointLeft(2).setScale(2).toPlainString());
        biz.put("subject", props.getSubjectPrefix() + " " + order.getCoins());
        biz.put("product_code", "QUICK_MSECURITY_PAY");
        biz.put("timeout_express", "15m");
        try {
            return json.writeValueAsString(biz);
        } catch (JsonProcessingException e) {
            log.error("build alipay biz_content failed: {}", e.getMessage());
            throw new BizException(ErrorCode.SYSTEM_ERROR, "支付参数生成失败");
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }
}