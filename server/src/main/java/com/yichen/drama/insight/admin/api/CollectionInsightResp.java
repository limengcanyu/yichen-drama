package com.yichen.drama.insight.admin.api;

import java.util.List;

/** 单个专题的效果。草稿专题也返回（只是数全为 0），运营能在上架前先看一眼口径。 */
public record CollectionInsightResp(
        int days,
        long id,
        String name,
        int status,
        CollectionInsightSummary summary,
        List<CollectionDailyPoint> daily,
        List<CollectionMemberInsight> members) {
}
