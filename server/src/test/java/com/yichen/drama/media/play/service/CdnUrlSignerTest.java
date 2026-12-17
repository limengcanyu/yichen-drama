package com.yichen.drama.media.play.service;

import com.yichen.drama.media.play.config.PlayCdnProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 签名规则必须与 Nginx 的 secure_link_md5 "${secret}$uri$exp" 逐字节一致，
 * 这里用独立实现的 MD5 反算一遍，避免「Java 自己验自己」的假绿。
 */
class CdnUrlSignerTest {

    private static final String SECRET = "unit-test-secret";

    private CdnUrlSigner signer() {
        PlayCdnProperties props = new PlayCdnProperties();
        props.setEnabled(true);
        props.setBaseUrl("https://cdn.example.com/");
        props.setSignSecret(SECRET);
        props.setOriginSecret("origin-secret");
        props.setSignTtl(Duration.ofHours(2));
        return new CdnUrlSigner(props);
    }

    @Test
    @DisplayName("签名等于 base64url(MD5(secret+uri+exp))，与 nginx 侧表达式同序")
    void sign_shouldMatchNginxFormula() throws Exception {
        long exp = 1_800_000_000L;
        String path = "/hls/1/2/720p/seg_007.ts";
        String expected = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("MD5").digest((SECRET + path + exp).getBytes()));

        assertThat(signer().sign(path, exp)).isEqualTo(expected);
    }

    @Test
    @DisplayName("换路径、换过期时间都得到不同签名；同输入稳定")
    void sign_shouldChangeWithPathAndExp() {
        CdnUrlSigner s = signer();
        long exp = 1_800_000_000L;
        assertThat(s.sign("/hls/1/2/720p/seg_007.ts", exp))
                .isEqualTo(s.sign("/hls/1/2/720p/seg_007.ts", exp))
                .isNotEqualTo(s.sign("/hls/1/2/720p/seg_008.ts", exp))
                .isNotEqualTo(s.sign("/hls/1/2/720p/seg_007.ts", exp + 1));
    }

    @Test
    @DisplayName("签名不含 +/= 等需要在 URL 里转义的字符")
    void sign_shouldBeUrlSafe() {
        String sig = signer().sign("/hls/1/2/720p/seg_000.ts", 1_800_000_000L);
        assertThat(sig).doesNotContain("+", "/", "=");
    }

    @Test
    @DisplayName("signedUrl 去掉 base-url 末尾斜杠，且带上 exp 与 sig")
    void signedUrl_shouldTrimBaseUrl() {
        String url = signer().signedUrl("/hls/1/2/master.m3u8");
        assertThat(url).startsWith("https://cdn.example.com/hls/1/2/master.m3u8?exp=")
                .contains("&sig=")
                .doesNotContain("com//hls");
    }

    @Test
    @DisplayName("verify：正确放行，改路径/改 exp/过期都拒绝")
    void verify_shouldRejectTamperingAndExpiry() {
        CdnUrlSigner s = signer();
        long future = Instant.now().plusSeconds(600).getEpochSecond();
        String sig = s.sign("/hls/1/2/master.m3u8", future);

        assertThat(s.verify("/hls/1/2/master.m3u8", future, sig)).isTrue();
        assertThat(s.verify("/hls/1/3/master.m3u8", future, sig)).isFalse();
        assertThat(s.verify("/hls/1/2/master.m3u8", future + 1, sig)).isFalse();
        assertThat(s.verify("/hls/1/2/master.m3u8", future, "")).isFalse();

        long past = Instant.now().minusSeconds(1).getEpochSecond();
        assertThat(s.verify("/hls/1/2/master.m3u8", past, s.sign("/hls/1/2/master.m3u8", past))).isFalse();
    }
}
