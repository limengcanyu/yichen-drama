package com.yichen.drama.insight.admin.api;

/**
 * 区间内的单剧汇总。
 * finishRate 与 avgProgress 均为 0–1 之间三位小数；plays 为 0 时 finishRate 给 0。
 */
public record DramaInsightSummary(
        int days,
        long plays,
        long episodes,
        long finishes,
        double finishRate,
        long users,
        long unlocks,
        double avgProgress) {
}