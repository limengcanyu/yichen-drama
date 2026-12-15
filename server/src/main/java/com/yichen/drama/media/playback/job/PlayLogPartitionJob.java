package com.yichen.drama.media.playback.job;

import com.yichen.drama.common.schedule.SchedulerLock;
import com.yichen.drama.media.playback.config.PlayLogProperties;
import com.yichen.drama.media.playback.service.PlayLogPartitionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 播放明细分区的每日维护（P6-06 从「每月 1 日」改成「每天」）。
 *
 * <p>原来每月只跑一次，DDL 一旦失败就要等 30 天，期间数据静默落进兜底分区 pmax。
 * 维护逻辑本身幂等，跑一次的成本只是一条 information_schema 查询加一次存在性探活，
 * 把失败窗口压到一天很划算。
 *
 * <p>DDL 会隐式提交，不能包事务；多实例下靠 {@link SchedulerLock} 收敛——
 * 两边同时 {@code ADD PARTITION}，一方必然吃 DDL 冲突。
 */
@Component
@ConditionalOnProperty(name = "yichen.drama.play-log.partition-job-enabled",
        havingValue = "true", matchIfMissing = true)
public class PlayLogPartitionJob {

    private static final Logger log = LoggerFactory.getLogger(PlayLogPartitionJob.class);

    private static final Duration LOCK_TTL = Duration.ofMinutes(30);

    private final PlayLogPartitionService partitionService;
    private final PlayLogProperties props;
    private final SchedulerLock lock;

    public PlayLogPartitionJob(PlayLogPartitionService partitionService, PlayLogProperties props,
                               SchedulerLock lock) {
        this.partitionService = partitionService;
        this.props = props;
        this.lock = lock;
    }

    @Scheduled(cron = "0 20 4 * * *", zone = "Asia/Shanghai")
    public void scheduled() {
        if (!props.isPartitionJobEnabled()) {
            return;
        }
        lock.tryRun("partition.daily", LOCK_TTL, this::maintain);
    }

    public void maintain() {
        try {
            partitionService.maintain();
        } catch (RuntimeException e) {
            // 没有 DDL 权限或表被锁时不要让定时线程反复刷栈；service 已经记过 error
            log.warn("scheduled partition maintenance skipped: {}", e.getMessage());
        }
    }
}