package com.yichen.drama.wallet.domain;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/**
 * 支付回调签名：对「订单号|渠道流水号|金额（分）」做 HMAC-SHA256，十六进制小写。
 * 真实微信/支付宝各有自己的验签规则，接真渠道时在适配层替换本类，控制器与订单逻辑不动。
 */
public final class PaySignature {

    private static final String ALGORITHM = "HmacSHA256";

    private PaySignature() {
    }

    public static String canonical(String orderNo, String channelNo, long amountCents) {
        return orderNo + "|" + channelNo + "|" + amountCents;
    }

    public static String sign(String secret, String orderNo, String channelNo, long amountCents) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            return HexFormat.of().formatHex(
                    mac.doFinal(canonical(orderNo, channelNo, amountCents)
                            .getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("支付签名计算失败", e);
        }
    }

    public static boolean verify(String secret, String orderNo, String channelNo,
                                 long amountCents, String sign) {
        if (sign == null || sign.isBlank()) {
            return false;
        }
        return java.security.MessageDigest.isEqual(
                sign(secret, orderNo, channelNo, amountCents).getBytes(StandardCharsets.UTF_8),
                sign.toLowerCase().getBytes(StandardCharsets.UTF_8));
    }

    /** 平台单号：YC + 秒级时间 + 6 位随机，长度 22，肉眼可排序、不可猜 */
    public static String newOrderNo(java.time.LocalDateTime now) {
        String ts = now.format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        int random = java.util.concurrent.ThreadLocalRandom.current().nextInt(100000, 1000000);
        return "YC" + ts + random;
    }
}
