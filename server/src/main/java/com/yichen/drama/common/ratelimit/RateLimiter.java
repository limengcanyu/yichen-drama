package com.yichen.drama.common.ratelimit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Redis 固定窗口计数器。
 *
 * <p>固定窗口在跨窗口边界时可能放过两倍突发，但 300/分 这个量级完全够用，
 * 换来的是每个接口只存一个 key（滑动窗口要多存 N 个）。
 *
 * <p>Redis 不可用时 fail-open：限流是保护措施，不能变成新的故障点。
 */
@Component
public class RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

    /** 多留 10 秒，避免窗口切完旧键立刻过期、又要重建 */
    private static final int EXPIRE_SLACK_SECONDS = 10;

    private final StringRedisTemplate redis;

    public RateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public record Decision(boolean allowed, long remaining, long retryAfterSeconds) {
        static Decision allow(long remaining) {
            return new Decision(true, remaining, 0);
        }

        static Decision reject(long retryAfter) {
            return new Decision(false, 0, retryAfter);
        }
    }

    public Decision tryAcquire(String identity, String bucket, String path,
                               int permits, int windowSeconds) {
        int window = windowSeconds <= 0 ? 60 : windowSeconds;
        long now = System.currentTimeMillis() / 1000;
        long index = RateLimitRules.windowIndex(now, window);
        String key = RateLimitRules.key(identity, bucket, path, index);
        try {
            Long count = redis.opsForValue().increment(key);
            if (count == null) {
                return Decision.allow(permits);
            }
            if (count == 1L) {
                redis.expire(key, Duration.ofSeconds(window + EXPIRE_SLACK_SECONDS));
            }
            if (count > permits) {
                return Decision.reject(RateLimitRules.retryAfterSeconds(now, window));
            }
            return Decision.allow(Math.max(0, permits - count));
        } catch (RuntimeException e) {
            log.warn("rate limiter unavailable, fail-open, key={} {}", key, e.toString());
            return Decision.allow(permits);
        }
    }
}