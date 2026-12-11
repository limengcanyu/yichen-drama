package com.yichen.drama.content.heat.service;

import com.yichen.drama.content.heat.domain.HeatRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.concurrent.TimeUnit;

/**
 * 热度计数：只往 Redis 当日 ZSET 加分，不碰数据库。
 * 失败一律吞掉只记 warn——热度是排序的锦上添花，不能反过来阻断播放和支付。
 */
@Service
public class HeatCounter {

    private static final Logger log = LoggerFactory.getLogger(HeatCounter.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    /** 覆盖跨天补刷（任务会刷昨天）与人工排查窗口 */
    private static final Duration DAILY_TTL = Duration.ofDays(8);
    /** 完播去重键活到次日 02:00 之后，给凌晨批次留出余量 */
    private static final int DEDUP_EXPIRE_HOUR = 2;

    private final StringRedisTemplate redis;

    public HeatCounter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** 播放一次（一次播放会话） */
    public void play(long dramaId) {
        add(dramaId, HeatRules.PLAY_SCORE);
    }

    /** 解锁一集，调用方必须确认扣币已经成功 */
    public void unlock(long dramaId) {
        add(dramaId, HeatRules.UNLOCK_SCORE);
    }

    /**
     * 完播：同一用户同一集同一天只加一次。
     * 播放器拖到最后会连续上报多条达线记录，不去重能刷出好几倍热度。
     */
    public void finish(long uid, long dramaId, long episodeId) {
        LocalDate today = LocalDate.now(ZONE);
        String key = HeatRules.finishDedupKey(today, uid, episodeId);
        try {
            Boolean first = redis.opsForValue().setIfAbsent(key, "1", dedupTtl());
            if (Boolean.TRUE.equals(first)) {
                add(dramaId, HeatRules.FINISH_SCORE);
            }
        } catch (RuntimeException e) {
            log.warn("heat finish failed uid={} episode={}: {}", uid, episodeId, e.getMessage());
        }
    }

    private void add(long dramaId, int score) {
        String key = HeatRules.dailyKey(LocalDate.now(ZONE));
        try {
            redis.opsForZSet().incrementScore(key, String.valueOf(dramaId), score);
            Long ttl = redis.getExpire(key, TimeUnit.SECONDS);
            if (ttl == null || ttl < 0) {
                redis.expire(key, DAILY_TTL);
            }
        } catch (RuntimeException e) {
            log.warn("heat add failed drama={} score={}: {}", dramaId, score, e.getMessage());
        }
    }

    private Duration dedupTtl() {
        ZonedDateTime expire = LocalDate.now(ZONE).plusDays(1)
                .atTime(DEDUP_EXPIRE_HOUR, 0).atZone(ZONE);
        Duration ttl = Duration.between(LocalDateTime.now(ZONE).atZone(ZONE), expire);
        return ttl.isNegative() || ttl.isZero() ? Duration.ofHours(26) : ttl;
    }
}