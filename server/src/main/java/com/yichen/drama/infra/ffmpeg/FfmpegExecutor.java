package com.yichen.drama.infra.ffmpeg;

import com.yichen.drama.media.domain.Profile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 只负责拼命令与跑进程，不掺业务判断。 */
public final class FfmpegExecutor {

    private static final int MAX_ERROR_LEN = 480;
    private static final int MAX_OUTPUT_LEN = 20_000;
    /** 进程结束后等读线程收尾的时间：正常情况几毫秒，留 2 秒给大输出 */
    private static final long READER_JOIN_MILLIS = 2_000;
    private static final long READER_JOIN_AFTER_KILL_MILLIS = 500;

    private FfmpegExecutor() {
    }

    /** 单档 HLS 切片命令；参数固定，便于单测比对。 */
    public static List<String> hlsCommand(String ffmpeg, Path input, Path profileDir, Profile profile) {
        List<String> cmd = new ArrayList<>();
        cmd.add(ffmpeg);
        cmd.add("-hide_banner");
        cmd.add("-loglevel");
        cmd.add("error");
        cmd.add("-y");
        cmd.add("-i");
        cmd.add(input.toAbsolutePath().toString());
        cmd.add("-vf");
        cmd.add("scale=" + profile.width() + ":" + profile.height());
        cmd.add("-c:v");
        cmd.add("libx264");
        cmd.add("-profile:v");
        cmd.add("main");
        cmd.add("-preset");
        cmd.add("veryfast");
        cmd.add("-b:v");
        cmd.add(profile.videoKbps() + "k");
        cmd.add("-maxrate");
        cmd.add((int) (profile.videoKbps() * 1.07) + "k");
        cmd.add("-bufsize");
        cmd.add((int) (profile.videoKbps() * 1.5) + "k");
        cmd.add("-c:a");
        cmd.add("aac");
        cmd.add("-b:a");
        cmd.add(profile.audioKbps() + "k");
        cmd.add("-ac");
        cmd.add("2");
        cmd.add("-ar");
        cmd.add("44100");
        cmd.add("-f");
        cmd.add("hls");
        cmd.add("-hls_time");
        cmd.add("6");
        cmd.add("-hls_playlist_type");
        cmd.add("vod");
        cmd.add("-hls_flags");
        cmd.add("independent_segments");
        cmd.add("-hls_segment_filename");
        cmd.add(profileDir.resolve("seg_%03d.ts").toAbsolutePath().toString());
        cmd.add(profileDir.resolve("index.m3u8").toAbsolutePath().toString());
        return cmd;
    }

    /** 生成测试素材的命令，仅测试与本地调试使用。 */
    public static List<String> sampleCommand(String ffmpeg, Path target, int seconds) {
        return List.of(
                ffmpeg, "-hide_banner", "-loglevel", "error", "-y",
                "-f", "lavfi", "-i", "testsrc=size=640x360:rate=25:duration=" + seconds,
                "-f", "lavfi", "-i", "sine=frequency=440:duration=" + seconds,
                "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p",
                "-c:a", "aac", "-shortest",
                target.toAbsolutePath().toString());
    }

    public static void execute(List<String> command, Duration timeout) {
        RunResult result;
        try {
            result = run(command, timeout);
        } catch (IOException e) {
            throw new FfmpegException("ffmpeg not executable: " + command.get(0), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FfmpegException("ffmpeg interrupted", e);
        }
        if (result.timedOut()) {
            throw new FfmpegException("ffmpeg timeout after " + timeout + ": " + truncate(result.output()));
        }
        if (result.exitCode() != 0) {
            throw new FfmpegException("ffmpeg exit " + result.exitCode() + ": " + truncate(result.output()));
        }
    }

    /** 用 ffmpeg -i 的输出解析时长；取不到返回 0，不抛异常（时长只影响展示，不该阻断转码）。 */
    public static int probeDurationSec(String ffmpeg, Path file, Duration timeout) {
        List<String> command = List.of(ffmpeg, "-hide_banner", "-i", file.toAbsolutePath().toString());
        RunResult result;
        try {
            result = run(command, timeout);
        } catch (IOException e) {
            return 0;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 0;
        }
        if (result.timedOut()) {
            return 0;
        }
        Matcher m = Pattern.compile("Duration: (\\d+):(\\d+):(\\d+)(?:\\.(\\d+))?")
                .matcher(result.output());
        if (!m.find()) {
            return 0;
        }
        int hours = Integer.parseInt(m.group(1));
        int minutes = Integer.parseInt(m.group(2));
        int seconds = Integer.parseInt(m.group(3));
        String fraction = m.group(4) == null ? "0" : m.group(4);
        int millis = Integer.parseInt((fraction + "00").substring(0, 3));
        return hours * 3600 + minutes * 60 + seconds + (millis >= 500 ? 1 : 0);
    }

    public static boolean available(String ffmpeg) {
        try {
            RunResult result = run(List.of(ffmpeg, "-version"), Duration.ofSeconds(10));
            return !result.timedOut() && result.exitCode() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    public static boolean isFilePresent(Path path) {
        return Files.isRegularFile(path) && path.toFile().length() > 0;
    }

    private record RunResult(int exitCode, String output, boolean timedOut) {
    }

    /**
     * 跑一个子进程并读取它的合并输出。
     * <p>
     * 输出必须由**独立线程**读：如果先同步 readLine 到流结束，ffmpeg 卡住时读不到 EOF，
     * 主线程永远走不到 waitFor，超时形同虚设，转码线程会被一直占住。
     */
    private static RunResult run(List<String> command, Duration timeout) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        StringBuilder collected = new StringBuilder();
        Thread reader = new Thread(() -> drain(process, collected), "ffmpeg-output");
        reader.setDaemon(true);
        reader.start();

        boolean finished;
        try {
            finished = process.waitFor(Math.max(1, timeout.toMillis()), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            process.destroyForcibly();
            reader.interrupt();
            throw e;
        }
        if (!finished) {
            process.destroyForcibly();
        }
        try {
            reader.join(finished ? READER_JOIN_MILLIS : READER_JOIN_AFTER_KILL_MILLIS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        String output;
        synchronized (collected) {
            output = collected.toString();
        }
        int exitCode = finished ? process.exitValue() : -1;
        return new RunResult(exitCode, output, !finished);
    }

    private static void drain(Process process, StringBuilder sink) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                // 超过上限仍继续读，只是不再收集：必须把流读完，否则子进程写满缓冲区会卡住
                synchronized (sink) {
                    if (sink.length() < MAX_OUTPUT_LEN) {
                        sink.append(line).append('\n');
                    }
                }
            }
        } catch (IOException ignored) {
            // 进程被强杀时流会关闭，属于预期
        }
    }

    private static String truncate(String text) {
        String trimmed = text == null ? "" : text.trim();
        return trimmed.length() <= MAX_ERROR_LEN ? trimmed : trimmed.substring(0, MAX_ERROR_LEN) + "…";
    }
}