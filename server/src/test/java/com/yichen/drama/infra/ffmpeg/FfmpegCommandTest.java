package com.yichen.drama.infra.ffmpeg;

import com.yichen.drama.media.domain.Profile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FfmpegCommandTest {

    @Test
    @DisplayName("单档 HLS 命令：分辨率、码率、切片时长、输出名都正确")
    void hlsCommand_shouldContainExpectedArgs() {
        List<String> cmd = FfmpegExecutor.hlsCommand(
                "ffmpeg", Path.of("/tmp/in.mp4"), Path.of("/tmp/out/720p"), Profile.P720);

        assertThat(cmd).contains("ffmpeg", "-i", "/tmp/in.mp4");
        assertThat(cmd).containsSubsequence("-vf", "scale=1280:720");
        assertThat(cmd).containsSubsequence("-b:v", "2800k");
        assertThat(cmd).containsSubsequence("-hls_time", "6");
        assertThat(cmd).containsSubsequence("-hls_playlist_type", "vod");
        assertThat(String.join(" ", cmd))
                .contains("seg_%03d.ts")
                .endsWith("720p/index.m3u8");
    }

    @Test
    @DisplayName("输出路径用绝对路径，避免 Worker 工作目录变化导致文件找不到")
    void hlsCommand_shouldUseAbsolutePaths() {
        List<String> cmd = FfmpegExecutor.hlsCommand(
                "ffmpeg", Path.of("in.mp4"), Path.of("out/360p"), Profile.P360);

        assertThat(cmd.stream().filter(a -> a.contains("index.m3u8")).findFirst().orElseThrow())
                .startsWith("/");
    }
}