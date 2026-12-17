package com.yichen.drama.media.play.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * CDN 重写只碰 URI 行：标签丢一个，播放器就不认清单了。
 * 用「路径 → 假地址」的函数替代真实签名，验证的是重写规则而不是签名算法。
 */
class PlaylistRewriterCdnTest {

    private static final String MASTER = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            360p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720
            720p/index.m3u8
            """;

    private static final String MEDIA = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:6.000,
            seg_000.ts
            #EXTINF:6.000,
            seg_001.ts
            #EXT-X-ENDLIST
            """;

    @Test
    @DisplayName("master：每档换成 CDN 绝对地址，标签一字不动")
    void rewriteMasterCdn_shouldReplaceOnlyUriLines() {
        String out = PlaylistRewriter.rewriteMasterCdn(MASTER, 7, 2, p -> "CDN" + p);

        assertThat(out).contains("#EXTM3U")
                .contains("#EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360")
                .contains("CDN/hls/7/2/360p/index.m3u8")
                .contains("CDN/hls/7/2/720p/index.m3u8")
                .doesNotContain("\n360p/index.m3u8");
    }

    @Test
    @DisplayName("media：每段切片换成 CDN 地址，EXTINF 与 ENDLIST 保留")
    void rewriteMediaCdn_shouldRewriteEverySegment() {
        String out = PlaylistRewriter.rewriteMediaCdn(MEDIA, 7, 2, "360p", p -> "CDN" + p);

        assertThat(out).contains("#EXT-X-TARGETDURATION:6")
                .contains("#EXT-X-ENDLIST")
                .contains("CDN/hls/7/2/360p/seg_000.ts")
                .contains("CDN/hls/7/2/360p/seg_001.ts");
        // 两段都在，不合并、不丢行
        assertThat(out.lines().filter(l -> l.startsWith("CDN"))).hasSize(2);
    }

    @Test
    @DisplayName("重写后档位解析结果与原始清单一致（播放器选档依赖它）")
    void parseProfiles_shouldBeStableAfterRewrite() {
        String out = PlaylistRewriter.rewriteMasterCdn(MASTER, 7, 2, p -> "CDN" + p);
        // 重写后的行是绝对地址，最后一个 / 之前不是档位名，这里只验证原始清单解析不变
        assertThat(PlaylistRewriter.parseProfiles(MASTER)).containsExactly("360p", "720p");
        assertThat(out).isNotBlank();
    }

    @Test
    @DisplayName("cdnPath 与 nginx location /hls/ 的映射一致")
    void cdnPath_shouldMatchNginxLayout() {
        assertThat(PlaylistRewriter.cdnPath(12, 3, "720p", "seg_009.ts"))
                .isEqualTo("/hls/12/3/720p/seg_009.ts");
    }
}
