package com.yichen.drama.media.worker;

import com.yichen.drama.infra.ffmpeg.FfmpegExecutor;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.infra.storage.StorageKey;
import com.yichen.drama.media.domain.TranscodeStatus;
import com.yichen.drama.media.service.TranscodeTaskService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Worker 端到端（默认不跑）：
 * ./mvnw test -Dyc.it.worker=true -Dtest=TranscodeWorkerIntegrationTest
 * 前置：compose 的 MySQL + RustFS 在跑、本机有 ffmpeg。
 */
@SpringBootTest(properties = {
        "yichen.drama.transcode.enabled=true",
        "yichen.drama.transcode.poll-interval-ms=300",
        "yichen.drama.transcode.profiles=360p",
        "yichen.drama.transcode.timeout=3m",
        "yichen.drama.storage.auto-create-bucket=true"
})
@ActiveProfiles("local")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@EnabledIfSystemProperty(named = "yc.it.worker", matches = "true")
class TranscodeWorkerIntegrationTest {

    private static final long DRAMA_ID = 9201;
    private static final int EPISODE_NO = 1;

    @Autowired
    private TranscodeTaskService service;

    @Autowired
    private ObjectStorage storage;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("落库一条待处理任务，Worker 自动取走、转码、上传并置为成功")
    void worker_shouldTranscodeQueuedTask() throws Exception {
        assumeTrue(FfmpegExecutor.available("ffmpeg"), "ffmpeg 不可用，跳过");
        jdbc.update("DELETE FROM transcode_task");

        Path work = Files.createTempDirectory("yc-worker-it");
        Path sample = work.resolve("sample.mp4");
        String sourceKey = StorageKey.source(DRAMA_ID, EPISODE_NO, "mp4");
        try {
            FfmpegExecutor.execute(FfmpegExecutor.sampleCommand("ffmpeg", sample, 3), Duration.ofMinutes(2));
            storage.put(sourceKey, sample, "video/mp4");

            service.createTask(DRAMA_ID, EPISODE_NO, sourceKey);

            Integer status = null;
            for (int i = 0; i < 120; i++) {
                status = jdbc.queryForObject(
                        "SELECT status FROM transcode_task WHERE drama_id = ? AND episode_no = ?",
                        Integer.class, DRAMA_ID, EPISODE_NO);
                if (status != null && (status == TranscodeStatus.SUCCESS.code()
                        || status == TranscodeStatus.FAILED.code())) {
                    break;
                }
                Thread.sleep(500);
            }

            assertThat(TranscodeStatus.of(status)).isEqualTo(TranscodeStatus.SUCCESS);
            assertThat(storage.exists(StorageKey.hlsMaster(DRAMA_ID, EPISODE_NO))).isTrue();
            assertThat(storage.exists(StorageKey.hlsFile(DRAMA_ID, EPISODE_NO, "360p", "index.m3u8"))).isTrue();
            // 源文件临时副本应被清理
            assertThat(Files.exists(Path.of(System.getProperty("java.io.tmpdir"),
                    "yichen-drama", "src-1.mp4"))).isFalse();
        } finally {
            try {
                storage.delete(sourceKey);
            } catch (Exception ignored) {
                // 清理失败不影响结论
            }
            deleteTree(work);
            jdbc.update("DELETE FROM transcode_task");
        }
    }

    private static void deleteTree(Path dir) {
        try (var walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }
}