package com.yichen.drama.insight.admin.api;

/** 趋势线上的一个点，没有数据的日期也占位补 0。 */
public record DailyPoint(
        String date,
        long revenueCents,
        long paidOrders,
        long unlocks,
        long newUsers,
        long plays,
        long finishes,
        long episodes) {
}
