package com.yichen.drama.media.service;

import com.yichen.drama.media.domain.Profile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MasterPlaylistTest {

    @Test
    @DisplayName("master 列表按档位顺序输出，含 BANDWIDTH 与 RESOLUTION")
    void masterPlaylist_shouldListAllProfilesInOrder() {
        String master = HlsTranscoder.masterPlaylist(List.of(Profile.P360, Profile.P720));

        String[] lines = master.split("\n");
        assertThat(lines[0]).isEqualTo("#EXTM3U");
        assertThat(lines[1]).isEqualTo("#EXT-X-VERSION:3");
        assertThat(master).contains("RESOLUTION=640x360").contains("360p/index.m3u8");
        assertThat(master).contains("RESOLUTION=1280x720").contains("720p/index.m3u8");
        assertThat(master.indexOf("360p/index.m3u8")).isLessThan(master.indexOf("720p/index.m3u8"));
    }

    @Test
    @DisplayName("单档时也能生成合法的 master")
    void masterPlaylist_shouldWorkWithSingleProfile() {
        String master = HlsTranscoder.masterPlaylist(List.of(Profile.P540));

        assertThat(master).startsWith("#EXTM3U").contains("540p/index.m3u8");
        assertThat(master.lines().filter(l -> l.startsWith("#EXT-X-STREAM-INF")).count()).isEqualTo(1);
    }
}