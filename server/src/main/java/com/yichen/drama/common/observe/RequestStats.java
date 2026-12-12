package com.yichen.drama.common.observe;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * 请求计数：按分钟分桶，只保留窗口内的桶。
 * <p>
 * 不用 Micrometer 的 Timer 是因为要看「最近 N 分钟的 5xx 率」，而 Timer 的累计值需要外部系统做窗口计算；
 * 这里用几十行内存计数就能回答「刚才那一分钟是不是坏了」。
 * 单实例内存计数，多实例部署时各自统计、各自告警（同一告警可能发多次，比漏报好）。
 */
@Component
public class RequestStats {

    public record Snapshot(long total, long errors, long slow) {

        public double errorRate() {
            return total == 0 ? 0 : (double) errors / total;
        }
    }

    private final Map<Long, Bucket> buckets = new ConcurrentHashMap<>();
    private final Clock clock;

    public RequestStats() {
        this(Clock.systemUTC());
    }

    RequestStats(Clock clock) {
        this.clock = clock;
    }

    public void record(int status, long elapsedMillis, long slowMillis) {
        long minute = clock.millis() / 60_000L;
        Bucket bucket = buckets.computeIfAbsent(minute, k -> new Bucket());
        bucket.total.increment();
        if (status >= 500) {
            bucket.errors.increment();
        }
        if (elapsedMillis >= slowMillis) {
            bucket.slow.increment();
        }
        evictOlderThan(minute - 60);
    }

    /** 最近 minutes 分钟的汇总（含当前这一分钟）。 */
    public Snapshot window(int minutes) {
        int span = Math.max(1, minutes);
        long now = clock.millis() / 60_000L;
        long from = now - span + 1;
        long total = 0;
        long errors = 0;
        long slow = 0;
        for (Map.Entry<Long, Bucket> e : buckets.entrySet()) {
            if (e.getKey() < from) {
                continue;
            }
            total += e.getValue().total.sum();
            errors += e.getValue().errors.sum();
            slow += e.getValue().slow.sum();
        }
        return new Snapshot(total, errors, slow);
    }

    private void evictOlderThan(long minute) {
        buckets.entrySet().removeIf(e -> e.getKey() < minute);
    }

    /** 测试用：清空计数。 */
    public void reset() {
        buckets.clear();
    }

    private static final class Bucket {
        private final LongAdder total = new LongAdder();
        private final LongAdder errors = new LongAdder();
        private final LongAdder slow = new LongAdder();
    }
}