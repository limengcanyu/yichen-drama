package com.yichen.drama.media.play.service;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.media.play.config.PlayProperties;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;

/**
 * 播放凭证：无状态 HMAC，绑定剧目与集号。
 * 格式 {@code <expEpochSecond>.<base64url(HMAC-SHA256(secret, "dramaId:episodeNo:exp"))>}。
 */
@Service
public class PlayTokenService {

    private static final String ALG = "HmacSHA256";
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private final PlayProperties props;

    public PlayTokenService(PlayProperties props) {
        this.props = props;
    }

    public PlayToken issue(long dramaId, int episodeNo) {
        Instant expiresAt = Instant.now().plus(props.getTokenTtl());
        long exp = expiresAt.getEpochSecond();
        String payload = payload(dramaId, episodeNo, exp);
        String token = exp + "." + ENCODER.encodeToString(sign(payload));
        return new PlayToken(token, expiresAt);
    }

    /** 校验失败抛 50003，调用方不必区分过期与篡改（对攻击者不提供信息）。 */
    public void verify(String token, long dramaId, int episodeNo) {
        if (token == null || token.isBlank()) {
            throw new BizException(ErrorCode.PLAY_TOKEN_INVALID);
        }
        int dot = token.indexOf('.');
        if (dot <= 0 || dot == token.length() - 1) {
            throw new BizException(ErrorCode.PLAY_TOKEN_INVALID);
        }
        long exp;
        try {
            exp = Long.parseLong(token.substring(0, dot));
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCode.PLAY_TOKEN_INVALID);
        }
        if (exp <= Instant.now().getEpochSecond()) {
            throw new BizException(ErrorCode.PLAY_TOKEN_INVALID);
        }
        byte[] provided;
        try {
            provided = DECODER.decode(token.substring(dot + 1));
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.PLAY_TOKEN_INVALID);
        }
        byte[] expected = sign(payload(dramaId, episodeNo, exp));
        if (!MessageDigest.isEqual(expected, provided)) {
            throw new BizException(ErrorCode.PLAY_TOKEN_INVALID);
        }
    }

    private String payload(long dramaId, int episodeNo, long exp) {
        return dramaId + ":" + episodeNo + ":" + exp;
    }

    private byte[] sign(String payload) {
        try {
            Mac mac = Mac.getInstance(ALG);
            mac.init(new SecretKeySpec(props.getSecret().getBytes(StandardCharsets.UTF_8), ALG));
            return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException | java.security.InvalidKeyException e) {
            throw new IllegalStateException("play token sign failed", e);
        }
    }

    public record PlayToken(String value, Instant expiresAt) {
    }
}