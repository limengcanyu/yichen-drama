package com.yichen.drama.insight.admin.api;

/**
 * 分集一行。reachRate = 本集观看人数 / 第 1 集观看人数（区间内），第 1 集为 1.0，分母为 0 时全 0。
 * users 是去重人数，plays 是播放会话数，两者都留，避免重看把漏斗看歪。
 */
public record EpisodeInsight(
        int no,
        long episodeId,
        boolean free,
        long coinPrice,
        long plays,
        long users,
        long finishes,
        double finishRate,
        double avgProgress,
        long unlocks,
        double reachRate) {
}