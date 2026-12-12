package com.yichen.drama.common.observe;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AlertRulesTest {

    private final ObserveProperties props = new ObserveProperties();

    @Test
    @DisplayName("样本不足时不告警：3 个请求里 1 个 5xx 也不报")
    void skipsWhenSampleTooSmall() {
        List<Alert> alerts = AlertRules.evaluate(snapshot(3, 1, 0, 0, null), props);
        assertThat(alerts).isEmpty();
    }

    @Test
    @DisplayName("5xx 率超阈值：200 个请求 5 个失败 = 2.5% 报 CRITICAL")
    void alertsOnHttpErrorRate() {
        List<Alert> alerts = AlertRules.evaluate(snapshot(200, 5, 0, 0, null), props);

        assertThat(alerts).anySatisfy(a -> {
            assertThat(a.code()).isEqualTo(AlertRules.CODE_HTTP_5XX);
            assertThat(a.level()).isEqualTo(Alert.LEVEL_CRITICAL);
            assertThat(a.message()).contains("2.50%").contains("5/200");
        });
    }

    @Test
    @DisplayName("5xx 率正好等于阈值不告警（严格大于才报）")
    void doesNotAlertAtExactThreshold() {
        assertThat(AlertRules.evaluate(snapshot(100, 1, 0, 0, null), props)).isEmpty();
    }

    @Test
    @DisplayName("转码失败率超阈值：50 个任务 5 个失败 = 10% 报 WARN")
    void alertsOnTranscodeFailureRate() {
        List<Alert> alerts = AlertRules.evaluate(snapshot(0, 0, 50, 5, null), props);

        assertThat(alerts).anySatisfy(a -> {
            assertThat(a.code()).isEqualTo(AlertRules.CODE_TRANSCODE);
            assertThat(a.level()).isEqualTo(Alert.LEVEL_WARN);
            assertThat(a.message()).contains("10.00%").contains("5/50");
        });
    }

    @Test
    @DisplayName("转码样本不足不告警")
    void skipsTranscodeWhenSampleTooSmall() {
        assertThat(AlertRules.evaluate(snapshot(0, 0, 5, 3, null), props)).isEmpty();
    }

    @Test
    @DisplayName("对账有差异就告警，不看样本")
    void alertsOnReconcileDiff() {
        List<Alert> alerts = AlertRules.evaluate(snapshot(0, 0, 0, 0, 2), props);

        assertThat(alerts).singleElement().satisfies(a -> {
            assertThat(a.code()).isEqualTo(AlertRules.CODE_RECONCILE);
            assertThat(a.level()).isEqualTo(Alert.LEVEL_CRITICAL);
            assertThat(a.message()).contains("2 条差异").contains("2026-12-11");
        });
    }

    @Test
    @DisplayName("对账差异为 0 或从未跑过（null）不告警")
    void noAlertWithoutReconcileDiff() {
        assertThat(AlertRules.evaluate(snapshot(0, 0, 0, 0, 0), props)).isEmpty();
        assertThat(AlertRules.evaluate(snapshot(0, 0, 0, 0, null), props)).isEmpty();
    }

    @Test
    @DisplayName("三条规则可同时触发")
    void alertsCanStack() {
        List<Alert> alerts = AlertRules.evaluate(snapshot(1000, 100, 100, 50, 3), props);

        assertThat(alerts).extracting(Alert::code)
                .containsExactlyInAnyOrder(AlertRules.CODE_HTTP_5XX, AlertRules.CODE_TRANSCODE,
                        AlertRules.CODE_RECONCILE);
    }

    private MetricsSnapshot snapshot(long httpTotal, long httpErrors, long transcodeTotal, long transcodeFailed,
                                     Integer diffs) {
        return new MetricsSnapshot(httpTotal, httpErrors, 0, 10,
                transcodeTotal, transcodeFailed, 60,
                diffs, diffs == null ? null : LocalDate.of(2026, 12, 11),
                Instant.parse("2026-12-12T10:00:00Z"));
    }
}