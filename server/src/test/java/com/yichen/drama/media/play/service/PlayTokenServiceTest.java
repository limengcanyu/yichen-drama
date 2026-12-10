package com.yichen.drama.media.play.service;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.media.play.config.PlayProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlayTokenServiceTest {

    private final PlayTokenService service = service(Duration.ofMinutes(10));

    @Test
    @DisplayName("签发后能校验通过，且绑定剧目与集号")
    void issueThenVerify_shouldPass() {
        PlayTokenService.PlayToken token = service.issue(9201, 1);

        assertThat(token.value()).contains(".");
        assertThat(token.expiresAt()).isNotNull();
        assertThatCode(() -> service.verify(token.value(), 9201, 1)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("换一集、换一部剧都不能用同一个 token")
    void verify_shouldRejectWhenBindingMismatch() {
        String token = service.issue(9201, 1).value();

        assertThatThrownBy(() -> service.verify(token, 9201, 2))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).errorCode())
                .isEqualTo(ErrorCode.PLAY_TOKEN_INVALID);
        assertThatThrownBy(() -> service.verify(token, 9202, 1)).isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("过期即失效，且不因过期时长不同而漏判")
    void verify_shouldRejectExpired() {
        PlayTokenService shortLived = service(Duration.ofSeconds(-1));
        String token = shortLived.issue(9201, 1).value();

        assertThatThrownBy(() -> shortLived.verify(token, 9201, 1)).isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("签名被篡改、格式不对、空值都拒绝")
    void verify_shouldRejectTampered() {
        String token = service.issue(9201, 1).value();
        String exp = token.substring(0, token.indexOf('.'));
        String sig = token.substring(token.indexOf('.') + 1);
        String flipped = sig.charAt(0) == 'A' ? "B" + sig.substring(1) : "A" + sig.substring(1);

        assertThatThrownBy(() -> service.verify(exp + "." + flipped, 9201, 1)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> service.verify(exp + "1." + sig, 9201, 1)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> service.verify("nodot", 9201, 1)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> service.verify("", 9201, 1)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> service.verify(null, 9201, 1)).isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("不同密钥签出的 token 互不认可")
    void verify_shouldRejectOtherSecret() {
        PlayProperties other = new PlayProperties();
        other.setSecret("another-secret");
        String token = new PlayTokenService(other).issue(9201, 1).value();

        assertThatThrownBy(() -> service.verify(token, 9201, 1)).isInstanceOf(BizException.class);
    }

    private static PlayTokenService service(Duration ttl) {
        PlayProperties props = new PlayProperties();
        props.setSecret("unit-test-secret");
        props.setTokenTtl(ttl);
        return new PlayTokenService(props);
    }
}