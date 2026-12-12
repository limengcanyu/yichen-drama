package com.yichen.drama.common.observe;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 定时评估告警。同一类告警在冷却期内只发一次，避免持续异常把日志和 IM 刷屏。
 */
@Component
public class AlertJob {

    private static final Logger log = LoggerFactory.getLogger(AlertJob.class);

    private final SystemMetricsService metricsService;
    private final AlertNotifier notifier;
    private final ObserveProperties props;
    private final Map<String, Instant> lastSent = new ConcurrentHashMap<>();

    public AlertJob(SystemMetricsService metricsService, AlertNotifier notifier, ObserveProperties props) {
        this.metricsService = metricsService;
        this.notifier = notifier;
        this.props = props;
    }

    @Scheduled(cron = "${yichen.drama.observe.alert-cron:0 */5 * * * *}", zone = "Asia/Shanghai")
    public void check() {
        if (!props.isEnabled()) {
            return;
        }
        try {
            MetricsSnapshot snapshot = metricsService.snapshot();
            List<Alert> alerts = AlertRules.evaluate(snapshot, props);
            if (alerts.isEmpty()) {
                clearExpired();
                return;
            }
            Instant now = Instant.now();
            List<Alert> fresh = alerts.stream().filter(a -> shouldSend(a.code(), now)).toList();
            if (fresh.isEmpty()) {
                return;
            }
            notifier.notify(fresh);
            fresh.forEach(a -> lastSent.put(a.code(), now));
        } catch (RuntimeException e) {
            log.warn("alert check failed: {}", e.toString());
        }
    }

    private boolean shouldSend(String code, Instant now) {
        Instant last = lastSent.get(code);
        return last == null || last.plus(props.getAlertCooldown()).isBefore(now);
    }

    private void clearExpired() {
        Instant now = Instant.now();
        lastSent.entrySet().removeIf(e -> e.getValue().plus(props.getAlertCooldown()).isBefore(now));
    }
}