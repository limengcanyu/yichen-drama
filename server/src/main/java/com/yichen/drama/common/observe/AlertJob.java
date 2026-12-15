package com.yichen.drama.common.observe;

import com.yichen.drama.common.schedule.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 定时评估告警。同一类告警在冷却期内只发一次，避免持续异常把日志和 IM 刷屏。
 * 冷却期记录在进程内存里，多实例时各自一份，所以还要靠 {@link SchedulerLock}
 * 保证同一时刻只有一个实例在评估并发通知。
 */
@Component
public class AlertJob {

    private static final Logger log = LoggerFactory.getLogger(AlertJob.class);

    /** 5 分钟一次（可配），锁给 4 分钟 */
    private static final Duration LOCK_TTL = Duration.ofMinutes(4);

    private final SystemMetricsService metricsService;
    private final AlertNotifier notifier;
    private final ObserveProperties props;
    private final SchedulerLock lock;
    private final Map<String, Instant> lastSent = new ConcurrentHashMap<>();

    public AlertJob(SystemMetricsService metricsService, AlertNotifier notifier, ObserveProperties props,
                    SchedulerLock lock) {
        this.metricsService = metricsService;
        this.notifier = notifier;
        this.props = props;
        this.lock = lock;
    }

    @Scheduled(cron = "${yichen.drama.observe.alert-cron:0 */5 * * * *}", zone = "Asia/Shanghai")
    public void check() {
        if (!props.isEnabled()) {
            return;
        }
        lock.tryRun("alert.check", LOCK_TTL, this::evaluateAndNotify);
    }

    private void evaluateAndNotify() {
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