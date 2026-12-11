package com.yichen.drama.wallet.reconcile;

import com.yichen.drama.wallet.config.ReconcileProperties;
import com.yichen.drama.wallet.reconcile.service.ReconcileService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;

/** 每天凌晨对昨天的账；单机跑，重跑同一天幂等。 */
@Component
public class ReconcileJob {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final ReconcileService reconcileService;
    private final ReconcileProperties props;

    public ReconcileJob(ReconcileService reconcileService, ReconcileProperties props) {
        this.reconcileService = reconcileService;
        this.props = props;
    }

    @Scheduled(cron = "${yichen.drama.reconcile.cron:0 10 3 * * *}", zone = "Asia/Shanghai")
    public void daily() {
        if (!props.isEnabled()) {
            return;
        }
        reconcileService.run(LocalDate.now(ZONE).minusDays(1));
    }
}