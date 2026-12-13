package com.yichen.drama.insight.admin.api;

/**
 * 一个付费行为群，互斥。「充值未消费」重点看：付了钱却一集没解锁，余额在沉淀。
 */
public record SegmentBehavior(
        String key,
        String label,
        long users,
        double share,
        long cents,
        double avgUnlocks) {
}
