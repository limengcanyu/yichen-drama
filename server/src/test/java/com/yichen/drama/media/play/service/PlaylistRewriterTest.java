package com.yichen.drama.media.play.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PlaylistRewriterTest {

    private static final String BASE = "http://localhost:8080";
    private static final String TOKEN = "1765000000.sig";

    private static final String MASTER = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-STREAM-INF:BANDWIDTH=900000,RESOLUTION=640x360,CODECS="avc1.4d401e,mp4a.40.2"
            360p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=1500000,RESOLUTION=960x540,CODECS="avc1.4d401e,mp4a.40.2"
            540p/index.m3u8
            """;

    private static final String MEDIA = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:6
            #EXTINF:6.000,
            seg_000.ts
            #EXTINF:3.200,
            seg_001.ts
            #EXT-X-ENDLIST
            """;

    @Test
    @DisplayName("master 的档位行改写成带 token 的绝对地址，标签原样保留")
    void rewriteMaster_shouldRewriteUrisOnly() {
        String out = PlaylistRewriter.rewriteMaster(MASTER, BASE, 9201, 1, TOKEN);

        assertThat(out).contains("#EXT-X-STREAM-INF:BANDWIDTH=900000,RESOLUTION=640x360");
        assertThat(out).contains("http://localhost:8080/api/v1/play/hls/9201/1/360p/index.m3u8?token=" + TOKEN);
        assertThat(out).contains("http://localhost:8080/api/v1/play/hls/9201/1/540p/index.m3u8?token=" + TOKEN);
        assertThat(out).doesNotContain("\n360p/index.m3u8");
    }

    @Test
    @DisplayName("单档清单的分片行全部改写成绝对地址")
    void rewriteMedia_shouldRewriteSegments() {
        String out = PlaylistRewriter.rewriteMedia(MEDIA, BASE, 9201, 1, "360p", TOKEN);

        assertThat(out).contains("#EXTINF:6.000,");
        assertThat(out).contains("http://localhost:8080/api/v1/play/hls/9201/1/360p/seg_000.ts?token=" + TOKEN);
        assertThat(out).contains("http://localhost:8080/api/v1/play/hls/9201/1/360p/seg_001.ts?token=" + TOKEN);
        assertThat(out).doesNotContain("\nseg_000.ts");
        assertThat(out).endsWith("#EXT-X-ENDLIST\n");
    }

    @Test
    @DisplayName("档位解析按清单顺序返回实际产出的档")
    void parseProfiles_shouldFollowPlaylistOrder() {
        assertThat(PlaylistRewriter.parseProfiles(MASTER)).containsExactly("360p", "540p");
        assertThat(PlaylistRewriter.parseProfiles("")).isEmpty();
        assertThat(PlaylistRewriter.parseProfiles(null)).isEmpty();
    }

    @Test
    @DisplayName("空清单重写不抛异常，输出为空")
    void rewrite_shouldTolerateEmpty() {
        assertThat(PlaylistRewriter.rewriteMaster("", BASE, 1, 1, TOKEN)).isEmpty();
        assertThat(PlaylistRewriter.rewriteMedia("", BASE, 1, 1, "360p", TOKEN)).isEmpty();
    }

    @Test
    @DisplayName("重写结果里每行 URI 都指向网关，不残留存储地址")
    void rewrite_shouldNotLeakStoragePath() {
        String out = PlaylistRewriter.rewriteMaster(MASTER, BASE, 9201, 1, TOKEN);

        List<String> uris = out.lines().filter(l -> l.startsWith("http")).toList();
        assertThat(uris).hasSize(2).allMatch(u -> u.startsWith(BASE + "/api/v1/play/hls/"));
    }
}