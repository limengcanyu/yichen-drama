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

/** 只负责拼命令与跑进程，不掺业务判断。 */
public final class FfmpegExecutor {

    private static final int MAX_ERROR_LEN = 480;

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
        Process process = null;
        try {
            process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .start();
            String output = readAll(process);
            boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new FfmpegException("ffmpeg timeout after " + timeout + ": " + truncate(output));
            }
            if (process.exitValue() != 0) {
                throw new FfmpegException("ffmpeg exit " + process.exitValue() + ": " + truncate(output));
            }
        } catch (IOException e) {
            throw new FfmpegException("ffmpeg not executable: " + command.get(0), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FfmpegException("ffmpeg interrupted", e);
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    /** 用 ffmpeg -i 的输出解析时长；取不到返回 0，不抛异常（时长只影响展示，不该阻断转码）。 */
    public static int probeDurationSec(String ffmpeg, Path file, Duration timeout) {
        Process process = null;
        try {
            process = new ProcessBuilder(ffmpeg, "-hide_banner", "-i", file.toAbsolutePath().toString())
                    .redirectErrorStream(true)
                    .start();
            String output = readAll(process);
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                return 0;
            }
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("Duration: (\\d+):(\\d+):(\\d+)(?:\\.(\\d+))?")
                    .matcher(output);
            if (!m.find()) {
                return 0;
            }
            int hours = Integer.parseInt(m.group(1));
            int minutes = Integer.parseInt(m.group(2));
            int seconds = Integer.parseInt(m.group(3));
            String fraction = m.group(4) == null ? "0" : m.group(4);
            int millis = Integer.parseInt((fraction + "00").substring(0, 3));
            return hours * 3600 + minutes * 60 + seconds + (millis >= 500 ? 1 : 0);
        } catch (IOException e) {
            return 0;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 0;
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    public static boolean available(String ffmpeg) {
        try {
            Process p = new ProcessBuilder(ffmpeg, "-version")
                    .redirectErrorStream(true)
                    .start();
            readAll(p);
            return p.waitFor(10, TimeUnit.SECONDS) && p.exitValue() == 0;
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

    private static String readAll(Process process) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (sb.length() < 20_000) {
                    sb.append(line).append('\n');
                }
            }
        }
        return sb.toString();
    }

    private static String truncate(String text) {
        String trimmed = text == null ? "" : text.trim();
        return trimmed.length() <= MAX_ERROR_LEN ? trimmed : trimmed.substring(0, MAX_ERROR_LEN) + "…";
    }
}