package com.yichen.drama.common.observe;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class RequestStatsTest {

    private static final long MINUTE = 60_000L;

    @Test
    @DisplayName("同分钟内累计总数、5xx、慢请求")
    void countsWithinMinute() {
        MutableClock clock = new MutableClock();
        RequestStats stats = new RequestStats(clock);

        stats.record(200, 30, 1000);
        stats.record(200, 1500, 1000);
        stats.record(500, 20, 1000);

        RequestStats.Snapshot s = stats.window(10);
        assertThat(s.total()).isEqualTo(3);
        assertThat(s.errors()).isEqualTo(1);
        assertThat(s.slow()).isEqualTo(1);
        assertThat(s.errorRate()).isCloseTo(1.0 / 3, org.assertj.core.data.Offset.offset(1e-9));
    }

    @Test
    @DisplayName("4xx 不计入 5xx，但计入总数")
    void fourXxIsNotError() {
        RequestStats stats = new RequestStats(new MutableClock());
        stats.record(404, 10, 1000);
        stats.record(429, 10, 1000);

        RequestStats.Snapshot s = stats.window(10);
        assertThat(s.total()).isEqualTo(2);
        assertThat(s.errors()).isZero();
        assertThat(s.errorRate()).isZero();
    }

    @Test
    @DisplayName("超出窗口的分钟桶不再计入")
    void dropsBucketsOutsideWindow() {
        MutableClock clock = new MutableClock();
        RequestStats stats = new RequestStats(clock);

        stats.record(500, 10, 1000);
        clock.advance(Duration.ofMinutes(11));

        assertThat(stats.window(10).total()).isZero();
    }

    @Test
    @DisplayName("窗口右边界：第 10 分钟前的数据仍在统计内")
    void keepsBucketAtWindowEdge() {
        MutableClock clock = new MutableClock();
        RequestStats stats = new RequestStats(clock);

        stats.record(200, 10, 1000);
        clock.advance(Duration.ofMinutes(9));

        RequestStats.Snapshot s = stats.window(10);
        assertThat(s.total()).isEqualTo(1);
        assertThat(s.errors()).isZero();
    }

    @Test
    @DisplayName("reset 后清零")
    void resetClears() {
        RequestStats stats = new RequestStats(new MutableClock());
        stats.record(500, 10, 1000);

        stats.reset();

        assertThat(stats.window(10).total()).isZero();
    }

    @Test
    @DisplayName("窗口配到 120 分钟时，90 分钟前的桶不会被提前清掉")
    void keepsBucketsAccordingToConfiguredWindow() {
        MutableClock clock = new MutableClock();
        RequestStats stats = new RequestStats(clock, 120);
        assertThat(stats.keepMinutes()).isEqualTo(121);

        stats.record(200, 10, 1000);
        clock.advance(Duration.ofMinutes(90));
        stats.record(200, 10, 1000); // 这次写入会顺带触发清理

        assertThat(stats.window(120).total()).isEqualTo(2);
        assertThat(stats.window(10).total()).isEqualTo(1);
    }

    @Test
    @DisplayName("保留分钟数不会小于 2，防窗口配置成 1 时边界数据全被清掉")
    void keepMinutesHasFloor() {
        assertThat(new RequestStats(new MutableClock(), 0).keepMinutes()).isEqualTo(2);
        assertThat(new RequestStats(new MutableClock(), 1).keepMinutes()).isEqualTo(2);
    }

    /** 可手动推进的时钟，避免测试依赖真实时间。 */
    private static final class MutableClock extends Clock {

        private Instant now = Instant.parse("2026-12-12T10:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}