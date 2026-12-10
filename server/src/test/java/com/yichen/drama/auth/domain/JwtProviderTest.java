package com.yichen.drama.auth.domain;

import com.yichen.drama.auth.config.AuthProperties;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtProviderTest {

    private final JwtProvider provider = provider(Duration.ofMinutes(15), Duration.ofDays(30));

    @Test
    @DisplayName("access 能解析出 uid、jti 与类型")
    void issueAccessThenParse() {
        JwtProvider.IssuedToken token = provider.issueAccess(1001L);

        Claims claims = provider.parseAccess(token.value());

        assertThat(provider.uidOf(claims)).isEqualTo(1001L);
        assertThat(claims.getId()).isEqualTo(token.jti());
        assertThat(claims.get("typ")).isEqualTo(JwtProvider.TYPE_ACCESS);
        assertThat(token.ttlSeconds()).isEqualTo(900L);
        assertThat(token.expiresAt()).isAfter(java.time.Instant.now());
    }

    @Test
    @DisplayName("refresh 不能当 access 用，access 也不能拿来刷新")
    void accessAndRefreshAreNotInterchangeable() {
        String refresh = provider.issueRefresh(1001L).value();
        String access = provider.issueAccess(1001L).value();

        assertThatThrownBy(() -> provider.parseAccess(refresh))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).errorCode())
                .isEqualTo(ErrorCode.TOKEN_EXPIRED);
        assertThatThrownBy(() -> provider.parseRefresh(access)).isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("空令牌 401，篡改或换密钥签发的一律 20002")
    void invalidTokensAreRejected() {
        assertThatThrownBy(() -> provider.parseAccess("  "))
                .extracting(e -> ((BizException) e).errorCode())
                .isEqualTo(ErrorCode.UNAUTHORIZED);

        String token = provider.issueAccess(1L).value();
        String tampered = token.substring(0, token.length() - 3) + "abc";
        assertThatThrownBy(() -> provider.parseAccess(tampered))
                .extracting(e -> ((BizException) e).errorCode())
                .isEqualTo(ErrorCode.TOKEN_EXPIRED);

        JwtProvider other = provider(Duration.ofMinutes(15), Duration.ofDays(30),
                "another-secret-key-with-enough-length-32");
        assertThatThrownBy(() -> other.parseAccess(token)).isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("过期令牌按 20002 处理")
    void expiredToken() {
        JwtProvider shortLived = provider(Duration.ofSeconds(-1), Duration.ofDays(30));

        String token = shortLived.issueAccess(1L).value();

        assertThatThrownBy(() -> shortLived.parseAccess(token))
                .extracting(e -> ((BizException) e).errorCode())
                .isEqualTo(ErrorCode.TOKEN_EXPIRED);
    }

    private JwtProvider provider(Duration accessTtl, Duration refreshTtl) {
        return provider(accessTtl, refreshTtl, "unit-test-secret-key-32-bytes-min!!");
    }

    private JwtProvider provider(Duration accessTtl, Duration refreshTtl, String secret) {
        AuthProperties props = new AuthProperties();
        props.setJwtSecret(secret);
        props.setAccessTtl(accessTtl);
        props.setRefreshTtl(refreshTtl);
        return new JwtProvider(props);
    }
}
