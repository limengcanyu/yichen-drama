package com.yichen.drama.media.domain;

import java.util.Arrays;
import java.util.Optional;

/** 清晰度档：分辨率、码率、带宽声明固定，避免散落在 FFmpeg 参数里。 */
public enum Profile {

    P360("360p", 640, 360, 800, 96),
    P540("540p", 960, 540, 1400, 128),
    P720("720p", 1280, 720, 2800, 128),
    P1080("1080p", 1920, 1080, 5000, 192);

    private final String key;
    private final int width;
    private final int height;
    private final int videoKbps;
    private final int audioKbps;

    Profile(String key, int width, int height, int videoKbps, int audioKbps) {
        this.key = key;
        this.width = width;
        this.height = height;
        this.videoKbps = videoKbps;
        this.audioKbps = audioKbps;
    }

    public String key() {
        return key;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public int videoKbps() {
        return videoKbps;
    }

    public int audioKbps() {
        return audioKbps;
    }

    /** master.m3u8 的 BANDWIDTH，按视频+音频总码率上浮 10% 估算。 */
    public int bandwidth() {
        return (videoKbps + audioKbps) * 1100;
    }

    public static Optional<Profile> of(String key) {
        return Arrays.stream(values()).filter(p -> p.key.equalsIgnoreCase(key)).findFirst();
    }

    public static Profile require(String key) {
        return of(key).orElseThrow(() -> new IllegalArgumentException("unsupported profile: " + key));
    }
}