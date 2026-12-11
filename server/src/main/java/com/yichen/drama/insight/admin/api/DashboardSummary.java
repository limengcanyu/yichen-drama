package com.yichen.drama.insight.admin.api;

/** 今天一天的核心指标；finishRate 为 0–1 之间三位小数。 */
public record DashboardSummary(
        String date,
        long revenueCents,
        long paidOrders,
        long unlocks,
        long newUsers,
        long plays,
        long finishes,
        long episodes,
        double finishRate) {
}
