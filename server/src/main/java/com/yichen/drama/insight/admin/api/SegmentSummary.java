package com.yichen.drama.insight.admin.api;

/**
 * 用户分群的头部指标。金额一律用「分」，不在这里转元，避免浮点金额。
 * arpu 与 arppu 分母不同：前者是全站用户，后者只算付费用户。
 */
public record SegmentSummary(
        long users,
        long payers,
        double payRate,
        long totalCents,
        long arpuCents,
        long arppuCents,
        double avgUnlocks) {
}
