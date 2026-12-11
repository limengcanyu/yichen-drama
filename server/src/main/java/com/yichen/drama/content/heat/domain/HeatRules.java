package com.yichen.drama.content.heat.domain;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 热度的纯规则：权重、衰减、Redis key 形状。
 * 权重与口径在 docs/06 冻结，这里不做成配置项，避免线上口径漂移。
 */
public final class HeatRules {

    /** 播放一次（一次播放会话） */
    public static final int PLAY_SCORE = 1;
    /** 完播一次（同一人同一集同一天只算一次） */
    public static final int FINISH_SCORE = 3;
    /** 解锁一集 */
    public static final int UNLOCK_SCORE = 5;

    /** 累计热度每 7 天摊薄一半 */
    private static final int DECAY_PERIOD_DAYS = 7;
    /** 当日热度不衰减，额外乘这个倍数抬名次 */
    private static final int TODAY_WEIGHT = 3;

    private static final String DAILY_PREFIX = "yc:v1:heat:drama:daily:";
    private static final String FLUSHED_PREFIX = "yc:v1:heat:drama:flushed:";
    private static final String FINISH_PREFIX = "yc:v1:heat:finish:";
    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    private HeatRules() {
    }

    /** 当日累计分的 ZSET */
    public static String dailyKey(LocalDate date) {
        return DAILY_PREFIX + date.format(DAY);
    }

    /** 当日已落库到 drama.heat 的分的 ZSET */
    public static String flushedKey(LocalDate date) {
        return FLUSHED_PREFIX + date.format(DAY);
    }

    /** 完播去重：同一用户同一集同一天只贡献一次完播热度 */
    public static String finishDedupKey(LocalDate date, long uid, long episodeId) {
        return FINISH_PREFIX + date.format(DAY) + ":" + uid + ":" + episodeId;
    }

    /** 一次播放 / 完播 / 解锁各算多少分 */
    public static int score(int plays, int finishes, int unlocks) {
        long raw = (long) Math.max(0, plays) * PLAY_SCORE
                + (long) Math.max(0, finishes) * FINISH_SCORE
                + (long) Math.max(0, unlocks) * UNLOCK_SCORE;
        return (int) Math.min(Integer.MAX_VALUE, raw);
    }

    /**
     * 排序分：历史热度按天摊薄 + 当日热度加权。
     * heat 是累计值，todayHeat 是其中今天产生的部分，所以要先把今天扣掉再衰减，
     * 否则当日热度会被「衰减 + 加权」算两遍。
     */
    public static int hotScore(long heat, long todayHeat, long daysSincePublish) {
        long today = Math.max(0L, todayHeat);
        long history = Math.max(0L, Math.max(0L, heat) - today);
        long days = Math.max(0L, daysSincePublish);
        double decayed = history / (1.0 + (double) days / DECAY_PERIOD_DAYS);
        long raw = Math.round(decayed) + today * TODAY_WEIGHT;
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0L, raw));
    }
}