package com.yichen.drama.wallet.reconcile;

import com.yichen.drama.common.schedule.SchedulerLock;
import com.yichen.drama.wallet.config.ReconcileProperties;
import com.yichen.drama.wallet.reconcile.service.ReconcileService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * 每天凌晨对昨天的账。重跑同一天幂等，但两个实例同时跑会互抢对账行，
 * 所以同样用 {@link SchedulerLock} 收敛。
 */
@Component
public class ReconcileJob {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private static final Duration LOCK_TTL = Duration.ofMinutes(30);

    private final ReconcileService reconcileService;
    private final ReconcileProperties props;
    private final SchedulerLock lock;

    public ReconcileJob(ReconcileService reconcileService, ReconcileProperties props, SchedulerLock lock) {
        this.reconcileService = reconcileService;
        this.props = props;
        this.lock = lock;
    }

    @Scheduled(cron = "${yichen.drama.reconcile.cron:0 10 3 * * *}", zone = "Asia/Shanghai")
    public void daily() {
        if (!props.isEnabled()) {
            return;
        }
        lock.tryRun("reconcile.daily", LOCK_TTL,
                () -> reconcileService.run(LocalDate.now(ZONE).minusDays(1)));
    }
}