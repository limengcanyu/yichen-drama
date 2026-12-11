package com.yichen.drama.insight.admin.api;

import java.util.List;

/** 数据看板：今日摘要 + 连续 N 天序列 + 区间热剧 Top 5。 */
public record DashboardResp(DashboardSummary summary, List<DailyPoint> series, List<TopDrama> topDramas) {
}
