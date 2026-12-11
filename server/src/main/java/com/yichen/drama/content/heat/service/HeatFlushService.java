package com.yichen.drama.content.heat.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yichen.drama.content.domain.ContentStatus;
import com.yichen.drama.content.entity.DramaEntity;
import com.yichen.drama.content.heat.domain.HeatRules;
import com.yichen.drama.content.mapper.DramaMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations.TypedTuple;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * 热度落库：把 Redis 当日累计分增量加到 drama.heat，并按公式重算 hot_score。
 * 增量 = 当日累计 - 当日已落库；重跑任务不会重复累加。
 */
@Service
public class HeatFlushService {

    private static final Logger log = LoggerFactory.getLogger(HeatFlushService.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final Duration DAILY_TTL = Duration.ofDays(8);

    private final DramaMapper dramaMapper;
    private final StringRedisTemplate redis;

    public HeatFlushService(DramaMapper dramaMapper, StringRedisTemplate redis) {
        this.dramaMapper = dramaMapper;
        this.redis = redis;
    }

    /**
     * 把一个日期的增量刷进库。返回实际更新的剧数。
     * 剧已删除时只补记 flushed，避免每批都重试同一条。
     */
    public int flush(LocalDate date) {
        String dailyKey = HeatRules.dailyKey(date);
        String flushedKey = HeatRules.flushedKey(date);

        Map<Long, Long> todayTotal;
        Map<Long, Long> already;
        try {
            todayTotal = scores(dailyKey);
            // 已刷标记读不到就整批放弃：当成 0 会把同一批分重复累加
            already = scores(flushedKey);
        } catch (RuntimeException e) {
            log.warn("heat flush skipped, redis unavailable: {}", e.getMessage());
            return 0;
        }
        if (todayTotal.isEmpty()) {
            return 0;
        }
        Map<Long, Long> pending = new LinkedHashMap<>();
        for (Map.Entry<Long, Long> entry : todayTotal.entrySet()) {
            if (entry.getValue() - already.getOrDefault(entry.getKey(), 0L) > 0) {
                pending.put(entry.getKey(), entry.getValue());
            }
        }
        if (pending.isEmpty()) {
            return 0;
        }

        Map<Long, DramaEntity> dramas = new HashMap<>();
        for (DramaEntity drama : dramaMapper.selectBatchIds(pending.keySet())) {
            dramas.put(drama.getId(), drama);
        }

        int updated = 0;
        for (Map.Entry<Long, Long> entry : pending.entrySet()) {
            long dramaId = entry.getKey();
            long total = entry.getValue();
            long delta = total - already.getOrDefault(dramaId, 0L);
            DramaEntity drama = dramas.get(dramaId);
            if (drama == null) {
                markFlushed(flushedKey, dramaId, total);
                continue;
            }
            if (dramaMapper.addHeat(dramaId, delta) == 0) {
                continue;
            }
            long newHeat = nz(drama.getHeat()) + delta;
            dramaMapper.updateHotScore(dramaId,
                    HeatRules.hotScore(newHeat, total, daysSince(drama, date)));
            markFlushed(flushedKey, dramaId, total);
            updated++;
        }
        return updated;
    }

    /**
     * 全量重算上线剧的排序分。只有这一步能让「今天没有新增热度」的老剧按时衰减。
     */
    public int recomputeAll() {
        LocalDate today = LocalDate.now(ZONE);
        Map<Long, Long> todayHeat;
        try {
            todayHeat = scores(HeatRules.dailyKey(today));
        } catch (RuntimeException e) {
            // Redis 挂了就把当日热度当成 0 重算，会把当天涨的分全部抹平，宁可跳过
            log.warn("heat recompute skipped, redis unavailable: {}", e.getMessage());
            return 0;
        }
        List<DramaEntity> rows = dramaMapper.selectList(new LambdaQueryWrapper<DramaEntity>()
                .eq(DramaEntity::getStatus, ContentStatus.DRAMA_ONLINE));

        int updated = 0;
        for (DramaEntity drama : rows) {
            long todayScore = todayHeat.getOrDefault(drama.getId(), 0L);
            int score = HeatRules.hotScore(nz(drama.getHeat()), todayScore, daysSince(drama, today));
            if (!Integer.valueOf(score).equals(drama.getHotScore())) {
                dramaMapper.updateHotScore(drama.getId(), score);
                updated++;
            }
        }
        return updated;
    }

    private Map<Long, Long> scores(String key) {
        Map<Long, Long> map = new LinkedHashMap<>();
        Set<TypedTuple<String>> tuples = redis.opsForZSet().rangeWithScores(key, 0, -1);
        if (tuples == null) {
            return map;
        }
        for (TypedTuple<String> tuple : tuples) {
            if (tuple.getValue() == null || tuple.getScore() == null) {
                continue;
            }
            try {
                map.put(Long.parseLong(tuple.getValue()), Math.round(tuple.getScore()));
            } catch (NumberFormatException e) {
                log.warn("heat zset {} has non-numeric member {}", key, tuple.getValue());
            }
        }
        return map;
    }

    private void markFlushed(String key, long dramaId, long total) {
        try {
            redis.opsForZSet().add(key, String.valueOf(dramaId), total);
            Long ttl = redis.getExpire(key, TimeUnit.SECONDS);
            if (ttl == null || ttl < 0) {
                redis.expire(key, DAILY_TTL);
            }
        } catch (RuntimeException e) {
            // 标记失败下一批会把同一段分再加一遍，热度虚高不可逆，这条必须按 error 盯
            log.error("heat flush marker failed key={} drama={}: {}", key, dramaId, e.getMessage());
        }
    }

    /** 距首次上线天数；草稿没有 published_at，用创建时间兜底，未来时间按 0 */
    private long daysSince(DramaEntity drama, LocalDate today) {
        LocalDate base = drama.getPublishedAt() != null
                ? drama.getPublishedAt().toLocalDate()
                : (drama.getCreatedAt() == null ? today : drama.getCreatedAt().toLocalDate());
        return Math.max(0L, ChronoUnit.DAYS.between(base, today));
    }

    private static long nz(Long value) {
        return value == null ? 0L : value;
    }
}