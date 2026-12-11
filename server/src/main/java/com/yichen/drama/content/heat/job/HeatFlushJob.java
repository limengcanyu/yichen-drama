package com.yichen.drama.content.heat.job;

import com.yichen.drama.content.heat.service.HeatFlushService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * 热度落库：每 5 分钟把 Redis 当日增量刷进 drama，每天凌晨全量重算排序分。
 * 单机跑，多实例需要分布式锁（与对账、关单、分区任务同一约束）。
 */
@Component
@ConditionalOnProperty(name = "yichen.drama.heat.flush-enabled",
        havingValue = "true", matchIfMissing = true)
public class HeatFlushJob {

    private static final Logger log = LoggerFactory.getLogger(HeatFlushJob.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final HeatFlushService flushService;

    public HeatFlushJob(HeatFlushService flushService) {
        this.flushService = flushService;
    }

    @Scheduled(cron = "0 */5 * * * *", zone = "Asia/Shanghai")
    public void scheduledFlush() {
        flushRecent();
    }

    @Scheduled(cron = "0 40 4 * * *", zone = "Asia/Shanghai")
    public void scheduledRecompute() {
        recompute();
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