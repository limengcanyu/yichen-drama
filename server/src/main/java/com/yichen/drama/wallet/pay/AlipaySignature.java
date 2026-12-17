package com.yichen.drama.wallet.pay;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * 支付宝 RSA2 签名规则（P19-03），纯函数，便于用本地密钥对做单测。
 *
 * <p>签名串规则：参数按 key 字典序，`k=v` 用 `&` 连接，跳过空值与 `sign`、`sign_type`。
 * 这条规则写错的表现是「沙箱里全都是验签失败」，所以单独拎出来并配测试。
 */
public final class AlipaySignature {

    private static final String ALGORITHM = "SHA256withRSA";

    private AlipaySignature() {
    }

    /** 待签名串：字典序、跳过空值与 sign / sign_type */
    public static String content(Map<String, String> params) {
        return new TreeMap<>(params).entrySet().stream()
                .filter(e -> e.getKey() != null && e.getValue() != null && !e.getValue().isBlank())
                .filter(e -> !"sign".equals(e.getKey()) && !"sign_type".equals(e.getKey()))
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining("&"));
    }

    /** 应用私钥签名，返回 Base64 */
    public static String sign(String privateKeyPem, String content) {
        try {
            Signature signer = Signature.getInstance(ALGORITHM);
            signer.initSign(privateKey(privateKeyPem));
            signer.update(content.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signer.sign());
        } catch (Exception e) {
            throw new IllegalStateException("支付宝签名失败：" + e.getMessage(), e);
        }
    }

    /** 支付宝公钥验签；签名缺失或格式非法都返回 false */
    public static boolean verify(String publicKeyPem, String content, String signBase64) {
        if (signBase64 == null || signBase64.isBlank()) {
            return false;
        }
        try {
            Signature verifier = Signature.getInstance(ALGORITHM);
            verifier.initVerify(publicKey(publicKeyPem));
            verifier.update(content.getBytes(StandardCharsets.UTF_8));
            return verifier.verify(Base64.getDecoder().decode(signBase64));
        } catch (Exception e) {
            return false;
        }
    }

    static PrivateKey privateKey(String pem) throws Exception {
        byte[] der = decode(pem);
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    static PublicKey publicKey(String pem) throws Exception {
        byte[] der = decode(pem);
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
    }

    /** 去掉 PEM 头尾与换行；也接受不带头的裸 Base64 */
    private static byte[] decode(String pem) {
        String cleaned = pem
                .replaceAll("-----(BEGIN|END)[A-Z ]*-----", "")
                .replaceAll("\\s", "");
        return Base64.getDecoder().decode(cleaned);
    }
}