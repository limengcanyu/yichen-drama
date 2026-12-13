package com.yichen.drama.insight.admin.api;

/**
 * 漏斗的一步。users 是「前 i 步都做过」的去重人数（严格交集），
 * rate 相对上一步，lost 是上一步人数减本步人数。
 */
public record FunnelStep(
        String key,
        String label,
        long users,
        double rate,
        long lost) {
}