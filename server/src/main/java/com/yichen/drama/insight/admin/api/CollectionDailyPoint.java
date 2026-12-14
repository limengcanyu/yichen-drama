package com.yichen.drama.insight.admin.api;

import java.time.LocalDate;

/** 专题的每日次数（不含人数：按天再算去重会让「一周合计」和「每天相加」对不上）。 */
public record CollectionDailyPoint(LocalDate date, long shows, long views, long clicks) {
}
