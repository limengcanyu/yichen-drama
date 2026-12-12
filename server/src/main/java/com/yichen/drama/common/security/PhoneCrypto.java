package com.yichen.drama.common.security;

import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 手机号的加解密与摘要，收敛在一个类里。
 *
 * <p>两列分工：
 * <ul>
 *   <li>{@link #hash} 确定性摘要，登录「按号找人」与唯一约束都靠它，能走索引；</li>
 *   <li>{@link #encrypt} 随机 IV 的 AES-256-GCM，只负责「需要时拿回明文」（发短信、客服核对）。
 *       同一号码每次密文都不同，避免从「密文相等」反推两个账号是同一个人。</li>
 * </ul>
 *
 * <p>摘要用 HMAC 而不是裸 SHA-256：手机号只有约 10^9 种，裸哈希一天就能穷举全表回来；
 * 加密钥后没有 key 就无法离线计算。这不是「可逆加密」，拿不到 key 也解不出号码。
 */
@Component
public class PhoneCrypto {

    private static final String VERSION = "v1";
    private static final String HMAC_ALG = "HmacSHA256";
    private static final String AES_ALG = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec hmacKey;
    private final SecretKeySpec aesKey;
    private final SecureRandom random = new SecureRandom();

    public PhoneCrypto(SecurityProperties props) {
        this.hmacKey = new SecretKeySpec(
                props.getPhoneHmacKey().getBytes(StandardCharsets.UTF_8), HMAC_ALG);
        this.aesKey = new SecretKeySpec(
                Base64.getDecoder().decode(props.getPhoneAesKey()), "AES");
    }

    /** 64 位十六进制摘要，可直接入库并建唯一索引。 */
    public String hash(String phone) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(hmacKey);
            byte[] out = mac.doFinal(phone.getBytes(StandardCharsets.UTF_8));
            return toHex(out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("手机号摘要失败", e);
        }
    }

    /** 返回 {@code v1.<base64(iv)>.<base64(密文+tag)>}。 */
    public String encrypt(String phone) {
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(AES_ALG);
            cipher.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(TAG_BITS, iv));
            byte[] cipherText = cipher.doFinal(phone.getBytes(StandardCharsets.UTF_8));
            Base64.Encoder b64 = Base64.getEncoder();
            return VERSION + "." + b64.encodeToString(iv) + "." + b64.encodeToString(cipherText);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("手机号加密失败", e);
        }
    }

    /** 解密；密文被篡改或格式不对直接抛异常，不返回可疑的「半个号码」。 */
    public String decrypt(String stored) {
        if (stored == null || stored.isBlank()) {
            throw new IllegalArgumentException("密文为空");
        }
        String[] parts = stored.split("\\.");
        if (parts.length != 3 || !VERSION.equals(parts[0])) {
            throw new IllegalArgumentException("不支持的密文格式");
        }
        try {
            Base64.Decoder b64 = Base64.getDecoder();
            byte[] iv = b64.decode(parts[1]);
            byte[] cipherText = b64.decode(parts[2]);
            Cipher cipher = Cipher.getInstance(AES_ALG);
            cipher.init(Cipher.DECRYPT_MODE, aesKey, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("手机号解密失败", e);
        }
    }

    /** 解密失败不抛，用于展示层——展示不出来就不显示号码，不能因此让接口 500。 */
    public String decryptOrNull(String stored) {
        try {
            return decrypt(stored);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    /** 是否为可识别的中国大陆手机号明文（用于兼容回填未完成的历史行）。 */
    public static boolean isPlainMobile(String value) {
        if (value == null || value.length() != 11) {
            return false;
        }
        if (value.charAt(0) != '1' || value.charAt(1) < '3' || value.charAt(1) > '9') {
            return false;
        }
        for (int i = 2; i < 11; i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }
}
