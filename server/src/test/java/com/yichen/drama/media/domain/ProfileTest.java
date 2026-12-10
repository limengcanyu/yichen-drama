package com.yichen.drama.media.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProfileTest {

    @Test
    @DisplayName("按 key 解析四档清晰度")
    void of_shouldResolveKnownProfiles() {
        assertThat(Profile.require("360p")).isEqualTo(Profile.P360);
        assertThat(Profile.require("1080P")).isEqualTo(Profile.P1080);
        assertThat(Profile.of("720p")).contains(Profile.P720);
    }

    @Test
    @DisplayName("未知清晰度直接拒绝，避免拼出无效 ffmpeg 参数")
    void require_shouldRejectUnknownProfile() {
        assertThatThrownBy(() -> Profile.require("4k"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("4k");
    }

    @Test
    @DisplayName("带宽声明高于码率之和，留出封装开销")
    void bandwidth_shouldExceedBitrateSum() {
        int bitrateSum = (Profile.P720.videoKbps() + Profile.P720.audioKbps()) * 1000;
        assertThat(Profile.P720.bandwidth()).isGreaterThan(bitrateSum);
    }
}