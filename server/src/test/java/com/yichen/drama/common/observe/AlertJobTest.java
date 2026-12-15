package com.yichen.drama.common.observe;

import com.yichen.drama.common.schedule.SchedulerLock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Instant;
import java.time.LocalDate;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AlertJobTest {

    private final SystemMetricsService metrics = Mockito.mock(SystemMetricsService.class);
    private final AlertNotifier notifier = Mockito.mock(AlertNotifier.class);
    private final ObserveProperties props = new ObserveProperties();
    private final SchedulerLock lock = Mockito.mock(SchedulerLock.class);

    /** 这里验的是告警本身，锁直接放行（锁的行为另有 SchedulerLockTest） */
    @BeforeEach
    void runTaskDirectly() {
        when(lock.tryRun(any(), any(), any())).thenAnswer(invocation -> {
            invocation.<Runnable>getArgument(2).run();
            return true;
        });
    }

    @Test
    @DisplayName("同一告警在冷却期内只发一次")
    void sendsOnceWithinCooldown() {
        when(metrics.snapshot()).thenReturn(diffSnapshot());
        AlertJob job = new AlertJob(metrics, notifier, props, lock);

        job.check();
        job.check();
        job.check();

        verify(notifier, times(1)).notify(anyList());
    }

    @Test
    @DisplayName("没有告警时不调推送")
    void silentWhenHealthy() {
        when(metrics.snapshot()).thenReturn(new MetricsSnapshot(10, 0, 0, 10, 10, 0, 60,
                0, LocalDate.of(2026, 12, 11), Instant.now()));
        AlertJob job = new AlertJob(metrics, notifier, props, lock);

        job.check();

        verify(notifier, never()).notify(any());
    }

    @Test
    @DisplayName("总开关关闭时不采集指标")
    void disabledSkipsEverything() {
        props.setEnabled(false);
        AlertJob job = new AlertJob(metrics, notifier, props, lock);

        job.check();

        verify(metrics, never()).snapshot();
        verify(notifier, never()).notify(any());
    }

    @Test
    @DisplayName("指标采集异常不影响任务本身")
    void survivesMetricsFailure() {
        when(metrics.snapshot()).thenThrow(new IllegalStateException("db down"));
        AlertJob job = new AlertJob(metrics, notifier, props, lock);

        job.check();

        verify(notifier, never()).notify(any());
    }

    private MetricsSnapshot diffSnapshot() {
        return new MetricsSnapshot(0, 0, 0, 10, 0, 0, 60,
                2, LocalDate.of(2026, 12, 11), Instant.now());
    }
}