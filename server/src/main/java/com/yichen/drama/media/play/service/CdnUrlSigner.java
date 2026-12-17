package com.yichen.drama.media.play.service;

import com.yichen.drama.media.play.config.PlayCdnProperties;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;

/**
 * CDN 防盗链签名：{@code sig = base64url(MD5(secret + uri + exp))}，与 Nginx 的
 * {@code secure_link_md5} 同一算法。阿里云 CDN 的 A/B 型鉴权、腾讯云 TypeA 也是这个式子，
 * 上云时只换 CDN 配置，不改代码。
 *
 * <p>签的是「对外 URI」（如 {@code /hls/1/1/master.m3u8}），不是回源后的应用路径——
 * CDN 校验发生在它自己的 location 上，见 deploy/cdn/nginx.conf.template。
 */
@Service
public class CdnUrlSigner {

    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    private final PlayCdnProperties props;

    public CdnUrlSigner(PlayCdnProperties props) {
        this.props = props;
    }

    public String sign(String path, long exp) {
        String raw = props.getSignSecret() + path + exp;
        try {
            byte[] digest = MessageDigest.getInstance("MD5").digest(raw.getBytes(StandardCharsets.UTF_8));
            return ENCODER.encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 unavailable", e);
        }
    }

    /** 拼出带 exp 与 sig 的完整地址；path 必须以 / 开头。 */
    public String signedUrl(String path) {
        long exp = Instant.now().plus(props.getSignTtl()).getEpochSecond();
        String base = props.getBaseUrl();
        String trimmed = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        return trimmed + path + "?exp=" + exp + "&sig=" + sign(path, exp);
    }

    /** 校验用：exp 已过或 sig 不符都返回 false，不区分（对攻击者不提供信息）。 */
    public boolean verify(String path, long exp, String sig) {
        if (sig == null || sig.isBlank() || exp <= Instant.now().getEpochSecond()) {
            return false;
        }
        byte[] expected = sign(path, exp).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, sig.getBytes(StandardCharsets.UTF_8));
    }
}
