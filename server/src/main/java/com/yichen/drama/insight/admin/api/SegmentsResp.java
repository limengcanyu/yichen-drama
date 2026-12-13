package com.yichen.drama.insight.admin.api;

import java.util.List;

/** 用户分群：两个视角 + 头部指标。tiers 与 behaviors 都固定 5 行，缺段补 0。 */
public record SegmentsResp(
        SegmentSummary summary,
        List<SegmentTier> tiers,
        List<SegmentBehavior> behaviors) {
}
