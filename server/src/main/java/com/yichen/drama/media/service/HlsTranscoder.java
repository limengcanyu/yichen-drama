package com.yichen.drama.media.service;

import com.yichen.drama.infra.ffmpeg.FfmpegExecutor;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.infra.storage.StorageKey;
import com.yichen.drama.media.config.TranscodeProperties;
import com.yichen.drama.media.domain.Profile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** 把源片切成多档 HLS 并上传。纯执行逻辑，不碰任务状态。 */
@Service
public class HlsTranscoder {

    private static final Logger log = LoggerFactory.getLogger(HlsTranscoder.class);
    private static final String M3U8_TYPE = "application/vnd.apple.mpegurl";
    private static final String TS_TYPE = "video/mp2t";

    private final TranscodeProperties props;
    private final ObjectStorage storage;

    public HlsTranscoder(TranscodeProperties props, ObjectStorage storage) {
        this.props = props;
        this.storage = storage;
    }

    public void transcodeAndUpload(long dramaId, int episodeNo, Path sourceFile) {
        if (!FfmpegExecutor.isFilePresent(sourceFile)) {
            throw new IllegalStateException("source file missing: " + sourceFile);
        }
        List<Profile> profiles = props.getProfiles().stream().map(Profile::require).toList();
        if (profiles.isEmpty()) {
            throw new IllegalStateException("no profile configured");
        }

        Path workDir = Path.of(props.getWorkDir(), "task-" + dramaId + "-" + episodeNo + "-" + System.nanoTime());
        try {
            Files.createDirectories(workDir);
            for (Profile profile : profiles) {
                Path profileDir = Files.createDirectories(workDir.resolve(profile.key()));
                FfmpegExecutor.execute(
                        FfmpegExecutor.hlsCommand(props.getFfmpegPath(), sourceFile, profileDir, profile),
                        props.getTimeout());
                if (!FfmpegExecutor.isFilePresent(profileDir.resolve("index.m3u8"))) {
                    throw new IllegalStateException("ffmpeg produced no playlist for " + profile.key());
                }
            }

            Path master = workDir.resolve("master.m3u8");
            Files.writeString(master, masterPlaylist(profiles), StandardCharsets.UTF_8);

            upload(dramaId, episodeNo, workDir, profiles, master);
            log.info("transcode done dramaId={} episodeNo={} profiles={}", dramaId, episodeNo, profiles.size());
        } catch (IOException e) {
            throw new UncheckedIOException("transcode io error", e);
        } finally {
            deleteQuietly(workDir);
        }
    }

    static String masterPlaylist(List<Profile> profiles) {
        StringBuilder sb = new StringBuilder("#EXTM3U\n#EXT-X-VERSION:3\n");
        for (Profile p : profiles) {
            sb.append("#EXT-X-STREAM-INF:BANDWIDTH=").append(p.bandwidth())
                    .append(",RESOLUTION=").append(p.width()).append('x').append(p.height())
                    .append(",CODECS=\"avc1.4d401e,mp4a.40.2\"\n")
                    .append(p.key()).append("/index.m3u8\n");
        }
        return sb.toString();
    }

    private void upload(long dramaId, int episodeNo, Path workDir, List<Profile> profiles, Path master)
            throws IOException {
        storage.put(StorageKey.hlsMaster(dramaId, episodeNo), master, M3U8_TYPE);
        for (Profile profile : profiles) {
            Path profileDir = workDir.resolve(profile.key());
            try (Stream<Path> files = Files.list(profileDir)) {
                for (Path file : files.toList()) {
                    String name = file.getFileName().toString();
                    String contentType = name.endsWith(".m3u8") ? M3U8_TYPE : TS_TYPE;
                    storage.put(StorageKey.hlsFile(dramaId, episodeNo, profile.key(), name), file, contentType);
                }
            }
        }
    }

    private void deleteQuietly(Path dir) {
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // 临时目录清理失败不影响主流程
                }
            });
        } catch (IOException e) {
            log.warn("cleanup work dir failed: {}", dir, e);
        }
    }
}