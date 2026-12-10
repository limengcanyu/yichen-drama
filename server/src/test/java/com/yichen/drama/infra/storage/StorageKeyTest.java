package com.yichen.drama.infra.storage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StorageKeyTest {

    @Test
    @DisplayName("封面与源文件 key 只含 ID 与编号，不含中文")
    void keys_shouldUseIdOnly() {
        String cover = StorageKey.cover(1024, "JPG");
        String source = StorageKey.source(1024, 3, "mp4");

        assertThat(cover).startsWith("drama/1024/cover/").endsWith(".jpg");
        assertThat(source).startsWith("drama/1024/ep3/src/").endsWith(".mp4");
        assertThat(cover).doesNotContain("易宸");
    }

    @Test
    @DisplayName("HLS 只接受固定四档清晰度")
    void hls_shouldRejectUnknownProfile() {
        assertThat(StorageKey.hls(1024, 1, "720p"))
                .isEqualTo("drama/1024/ep1/hls/720p/index.m3u8");

        assertThatThrownBy(() -> StorageKey.hls(1024, 1, "4k"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("profile");
    }

    @Test
    @DisplayName("非法扩展名与集号被拒绝")
    void keys_shouldRejectIllegalInput() {
        assertThatThrownBy(() -> StorageKey.source(1024, 0, "mp4"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> StorageKey.cover(1024, "../../etc/passwd"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}