package com.yichen.drama.media.play.api;

import com.yichen.drama.media.play.config.PlayCdnProperties;
import jakarta.annotation.PostConstruct;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 回源鉴权。CDN 向外回源时带 {@code X-Yc-Origin}，源站只认这个头——
 * 否则任何人直连 8080 都能绕过 CDN 的 secure_link，签名白做。
 *
 * <p>关闭 CDN 时本类完全放行，直出链路行为不变。
 */
@Component
public class PlayCdnGuard {

    public static final String ORIGIN_HEADER = "X-Yc-Origin";

    private final PlayCdnProperties props;

    public PlayCdnGuard(PlayCdnProperties props) {
        this.props = props;
    }

    /** 开关打开却缺配置，启动即失败：宁可不启动，也不要白天播到一半才发现。 */
    @PostConstruct
    void checkReady() {
        if (props.isEnabled() && !props.ready()) {
            throw new IllegalStateException(
                    "yichen.drama.play.cdn.enabled=true 但 base-url / sign-secret / origin-secret / sign-ttl 未配齐");
        }
    }

    public boolean cdnMode() {
        return props.isEnabled();
    }

    /** CDN 模式下必须带回源头；不匹配一律 403（不套业务错误码，播放器只认 HTTP 状态）。 */
    public void requireOrigin(String provided) {
        if (!props.isEnabled()) {
            return;
        }
        if (provided == null || provided.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "missing origin header");
        }
        boolean ok = MessageDigest.isEqual(
                provided.getBytes(StandardCharsets.UTF_8),
                props.getOriginSecret().getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "bad origin header");
        }
    }
}
