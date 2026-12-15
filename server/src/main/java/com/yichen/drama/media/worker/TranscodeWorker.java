package com.yichen.drama.media.worker;

import com.yichen.drama.content.service.EpisodeStateService;
import com.yichen.drama.infra.ffmpeg.FfmpegExecutor;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.media.config.TranscodeProperties;
import com.yichen.drama.media.domain.TranscodeStatus;
import com.yichen.drama.media.entity.TranscodeTaskEntity;
import com.yichen.drama.media.service.HlsTranscoder;
import com.yichen.drama.media.service.TranscodeTaskService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 轮询式 Worker。靠 SKIP LOCKED 保证多实例也不会重复处理，多实例并行是期望行为
 * （两台机器一起转码更快）——<b>不要</b>给它加 {@code SchedulerLock}，那会把并发压成 1。
 * 转码在事务外执行：抢占提交后立刻释放行锁，不让长任务把事务拖住。
 */
@Component
public class TranscodeWorker {

    private static final Logger log = LoggerFactory.getLogger(TranscodeWorker.class);

    private final TranscodeTaskService taskService;
    private final HlsTranscoder transcoder;
    private final ObjectStorage storage;
    private final TranscodeProperties props;
    private final EpisodeStateService episodeStateService;

    public TranscodeWorker(TranscodeTaskService taskService, HlsTranscoder transcoder,
                           ObjectStorage storage, TranscodeProperties props,
                           EpisodeStateService episodeStateService) {
        this.taskService = taskService;
        this.transcoder = transcoder;
        this.storage = storage;
        this.props = props;
        this.episodeStateService = episodeStateService;
    }

    @Scheduled(fixedDelayString = "${yichen.drama.transcode.poll-interval-ms:5000}")
    public void poll() {
        if (!props.isEnabled()) {
            return;
        }
        for (int i = 0; i < Math.max(1, props.getConcurrency()); i++) {
            TranscodeTaskEntity task = taskService.claimNext();
            if (task == null) {
                return;
            }
            process(task);
        }
    }

    private void process(TranscodeTaskEntity task) {
        Path source = null;
        try {
            source = Path.of(props.getWorkDir(), "src-" + task.getId() + ".mp4");
            Files.createDirectories(source.getParent());
            storage.download(task.getSourceKey(), source);
            transcoder.transcodeAndUpload(task.getDramaId(), task.getEpisodeNo(), source);
            int durationSec = FfmpegExecutor.probeDurationSec(props.getFfmpegPath(), source, java.time.Duration.ofSeconds(30));
            taskService.markSuccess(task.getId(), task.getStatus());
            episodeStateService.markReady(task.getDramaId(), task.getEpisodeNo(), durationSec);
        } catch (Exception e) {
            log.error("transcode failed id={} dramaId={} episodeNo={}",
                    task.getId(), task.getDramaId(), task.getEpisodeNo(), e);
            TranscodeStatus next = taskService.markFailed(task, e.getMessage());
            if (next == TranscodeStatus.PENDING) {
                log.info("transcode task requeued id={}", task.getId());
            } else {
                episodeStateService.markFailed(task.getDramaId(), task.getEpisodeNo());
            }
        } finally {
            deleteQuietly(source);
        }
    }

    private void deleteQuietly(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("delete source failed: {}", file, e);
        }
    }
}