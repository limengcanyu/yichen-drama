package com.yichen.drama.insight.admin.api;

/** 一个累计充值档位。cents 是该段用户充值总和，revenueShare 是它占全站充值额的比例。 */
public record SegmentTier(
        String key,
        String label,
        long users,
        double share,
        long cents,
        double revenueShare,
        double avgUnlocks) {
}
