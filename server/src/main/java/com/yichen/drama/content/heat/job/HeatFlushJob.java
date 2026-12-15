package com.yichen.drama.content.heat.job;

import com.yichen.drama.common.schedule.SchedulerLock;
import com.yichen.drama.content.heat.service.HeatFlushService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * 热度落库：每 5 分钟把 Redis 当日增量刷进 drama，每天凌晨全量重算排序分。
 * 多实例下靠 {@link SchedulerLock} 收敛：同一时刻只有一个实例在刷，否则热度会翻倍。
 */
@Component
@ConditionalOnProperty(name = "yichen.drama.heat.flush-enabled",
        havingValue = "true", matchIfMissing = true)
public class HeatFlushJob {

    private static final Logger log = LoggerFactory.getLogger(HeatFlushJob.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    /** 5 分钟一次，锁给 4 分钟：任务跑超了就让下一轮接上 */
    private static final Duration FLUSH_TTL = Duration.ofMinutes(4);
    /** 每天一次的任务，30 分钟远超实际耗时，留足余量 */
    private static final Duration RECOMPUTE_TTL = Duration.ofMinutes(30);

    private final HeatFlushService flushService;
    private final SchedulerLock lock;

    public HeatFlushJob(HeatFlushService flushService, SchedulerLock lock) {
        this.flushService = flushService;
        this.lock = lock;
    }

    @Scheduled(cron = "0 */5 * * * *", zone = "Asia/Shanghai")
    public void scheduledFlush() {
        lock.tryRun("heat.flush", FLUSH_TTL, this::flushRecent);
    }

    @Scheduled(cron = "0 40 4 * * *", zone = "Asia/Shanghai")
    public void scheduledRecompute() {
        lock.tryRun("heat.recompute", RECOMPUTE_TTL, this::recompute);
    }

    /** 昨天 + 今天都刷：23:58 之后加的分留给下一批，跨天不丢 */
    public void flushRecent() {
        try {
            LocalDate today = LocalDate.now(ZONE);
            int yesterday = flushService.flush(today.minusDays(1));
            int current = flushService.flush(today);
            if (yesterday + current > 0) {
                log.info("heat flushed dramas={} (yesterday={}, today={})",
                        yesterday + current, yesterday, current);
            }
        } catch (RuntimeException e) {
            log.error("heat flush failed: {}", e.getMessage(), e);
        }
    }

    public void recompute() {
        try {
            int updated = flushService.recomputeAll();
            if (updated > 0) {
                log.info("heat recomputed dramas={}", updated);
            }
        } catch (RuntimeException e) {
            log.error("heat recompute failed: {}", e.getMessage(), e);
        }
    }
}