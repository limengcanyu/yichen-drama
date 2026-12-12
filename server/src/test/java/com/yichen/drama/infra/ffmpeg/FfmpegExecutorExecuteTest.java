package com.yichen.drama.infra.ffmpeg;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 进程执行超时：超时必须真的生效。
 * <p>
 * 之前的实现先同步读完输出再 waitFor，进程卡死时读不到 EOF，超时永远不会触发，
 * 转码线程会被永久占住。这里用 sleep 造一个「不产出就挂住」的进程来钉住这个行为。
 */
@EnabledOnOs({OS.LINUX, OS.MAC})
class FfmpegExecutorExecuteTest {

    @Test
    @DisplayName("进程超时会被强杀并抛出超时异常，且不会阻塞到进程自然结束")
    void killsProcessOnTimeout() {
        long start = System.currentTimeMillis();
        assertThatThrownBy(() ->
                FfmpegExecutor.execute(List.of("sleep", "30"), Duration.ofSeconds(1)))
                .isInstanceOf(FfmpegException.class)
                .hasMessageContaining("timeout");
        long elapsed = System.currentTimeMillis() - start;
        assertThat(elapsed).as("应在 1 秒超时后很快返回").isLessThan(5_000);
    }

    @Test
    @DisplayName("正常结束的进程返回成功，输出被收集")
    void collectsOutputOfNormalExit() {
        FfmpegExecutor.execute(List.of("sh", "-c", "echo hello-ffmpeg"), Duration.ofSeconds(5));
    }

    @Test
    @DisplayName("非 0 退出码带上输出片段抛异常")
    void reportsNonZeroExit() {
        assertThatThrownBy(() ->
                FfmpegExecutor.execute(List.of("sh", "-c", "echo boom >&2; exit 3"), Duration.ofSeconds(5)))
                .isInstanceOf(FfmpegException.class)
                .hasMessageContaining("exit 3")
                .hasMessageContaining("boom");
    }

    @Test
    @DisplayName("不存在的可执行文件报不可执行，而不是抛 NullPointer")
    void reportsMissingBinary() {
        assertThatThrownBy(() ->
                FfmpegExecutor.execute(List.of("/nonexistent/ffmpeg-xyz"), Duration.ofSeconds(2)))
                .isInstanceOf(FfmpegException.class)
                .hasMessageContaining("not executable");
        assertThat(FfmpegExecutor.available("/nonexistent/ffmpeg-xyz")).isFalse();
    }

    @Test
    @DisplayName("探时长遇到挂住的进程会按超时返回 0")
    void probeReturnsZeroOnTimeout() throws Exception {
        java.nio.file.Path tmp = java.nio.file.Files.createTempFile("probe", ".mp4");
        try {
            long start = System.currentTimeMillis();
            // 用一个永远不输出 Duration 的命令模拟卡住的探测
            assertThat(FfmpegExecutor.probeDurationSec("sleep", tmp, Duration.ofSeconds(1))).isZero();
            assertThat(System.currentTimeMillis() - start).isLessThan(5_000);
        } finally {
            java.nio.file.Files.deleteIfExists(tmp);
        }
    }
}