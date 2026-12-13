package com.yichen.drama.insight.admin.api;

/**
 * 用户分群的头部指标。金额一律用「分」，不在这里转元，避免浮点金额。
 * arpu 与 arppu 分母不同：前者是窗口内用户，后者只算窗口内付费用户。
 *
 * <p>P12-01 起带时间维度：windowDays = 0 表示全站累计口径，此时 newUsers / firstPayers
 * 分别等于 users / payers——累计没有「新增」概念，返回全量比返回 0 更不容易被误读成没人注册。
 *
 * <p>firstPayRate 是「首充用户占窗口内付费用户的比例」，不是「首充 / 新增注册」：
 * 老账号在窗口内首次付费是真实存在的情况，用新增注册做分母会算出大于 100% 的比率。
 */
public record SegmentSummary(
        long windowDays,
        long users,
        long payers,
        double payRate,
        long totalCents,
        long arpuCents,
        long arppuCents,
        double avgUnlocks,
        long newUsers,
        long firstPayers,
        double firstPayRate) {
}