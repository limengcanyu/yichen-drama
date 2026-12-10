package com.yichen.drama.media.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.yichen.drama.media.config.TranscodeProperties;
import com.yichen.drama.media.domain.RetryPolicy;
import com.yichen.drama.media.domain.TranscodeStatus;
import com.yichen.drama.media.entity.TranscodeTaskEntity;
import com.yichen.drama.media.mapper.TranscodeTaskMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/** 任务的生命周期：建、抢、结。所有状态迁移都在这里收口。 */
@Service
public class TranscodeTaskService {

    private static final Logger log = LoggerFactory.getLogger(TranscodeTaskService.class);
    private static final int ERROR_MSG_MAX = 480;

    private final TranscodeTaskMapper mapper;
    private final TranscodeProperties props;

    public TranscodeTaskService(TranscodeTaskMapper mapper, TranscodeProperties props) {
        this.mapper = mapper;
        this.props = props;
    }

    @Transactional
    public Long createTask(long dramaId, int episodeNo, String sourceKey) {
        TranscodeTaskEntity task = new TranscodeTaskEntity();
        task.setDramaId(dramaId);
        task.setEpisodeNo(episodeNo);
        task.setSourceKey(sourceKey);
        task.setStatus(TranscodeStatus.PENDING.code());
        task.setRetryCount(0);
        mapper.insert(task);
        log.info("transcode task created id={} dramaId={} episodeNo={}", task.getId(), dramaId, episodeNo);
        return task.getId();
    }

    /** 抢占一条待处理任务；返回 null 表示当前没有可做的事。 */
    @Transactional
    public TranscodeTaskEntity claimNext() {
        TranscodeTaskEntity task = mapper.claimNext(props.getMaxRetry());
        if (task == null) {
            return null;
        }
        LocalDateTime now = LocalDateTime.now();
        mapper.update(null, new LambdaUpdateWrapper<TranscodeTaskEntity>()
                .eq(TranscodeTaskEntity::getId, task.getId())
                .set(TranscodeTaskEntity::getStatus, TranscodeStatus.RUNNING.code())
                .set(TranscodeTaskEntity::getStartedAt, now));
        task.setStatus(TranscodeStatus.RUNNING.code());
        task.setStartedAt(now);
        log.info("transcode task claimed id={}", task.getId());
        return task;
    }

    @Transactional
    public void markSuccess(long id, int currentStatus) {
        requireTransit(currentStatus, TranscodeStatus.SUCCESS);
        mapper.update(null, new LambdaUpdateWrapper<TranscodeTaskEntity>()
                .eq(TranscodeTaskEntity::getId, id)
                .set(TranscodeTaskEntity::getStatus, TranscodeStatus.SUCCESS.code())
                .set(TranscodeTaskEntity::getErrorMsg, null)
                .set(TranscodeTaskEntity::getFinishedAt, LocalDateTime.now()));
        log.info("transcode task success id={}", id);
    }

    /** 失败按重试策略决定回队列还是终结，返回最终落入的状态。 */
    @Transactional
    public TranscodeStatus markFailed(TranscodeTaskEntity task, String error) {
        TranscodeStatus current = TranscodeStatus.of(task.getStatus());
        TranscodeStatus next = RetryPolicy.afterFailure(task.getRetryCount(), props.getMaxRetry());
        requireTransit(current.code(), next);

        LambdaUpdateWrapper<TranscodeTaskEntity> update = new LambdaUpdateWrapper<TranscodeTaskEntity>()
                .eq(TranscodeTaskEntity::getId, task.getId())
                .set(TranscodeTaskEntity::getStatus, next.code())
                .set(TranscodeTaskEntity::getRetryCount, task.getRetryCount() + 1)
                .set(TranscodeTaskEntity::getErrorMsg, trim(error));

        if (next == TranscodeStatus.FAILED) {
            update.set(TranscodeTaskEntity::getFinishedAt, LocalDateTime.now());
        } else {
            update.set(TranscodeTaskEntity::getStartedAt, null).set(TranscodeTaskEntity::getFinishedAt, null);
        }
        mapper.update(null, update);

        log.warn("transcode task failed id={} retryCount={} next={} msg={}",
                task.getId(), task.getRetryCount() + 1, next, trim(error));
        return next;
    }

    private void requireTransit(int currentCode, TranscodeStatus target) {
        TranscodeStatus current = TranscodeStatus.of(currentCode);
        if (!current.canTransitTo(target)) {
            throw new IllegalStateException("illegal transcode status transit: " + current + " -> " + target);
        }
    }

    private String trim(String error) {
        if (error == null || error.isBlank()) {
            return "unknown error";
        }
        String oneLine = error.replaceAll("\\s+", " ").trim();
        return oneLine.length() <= ERROR_MSG_MAX ? oneLine : oneLine.substring(0, ERROR_MSG_MAX);
    }
}