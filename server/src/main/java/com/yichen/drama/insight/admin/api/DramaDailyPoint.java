package com.yichen.drama.insight.admin.api;

/** 单剧每日一个点，没有数据的日期补 0 占位。 */
public record DramaDailyPoint(
        String date,
        long plays,
        long episodes,
        long finishes,
        long unlocks,
        long users) {
}