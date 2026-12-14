package com.yichen.drama.content.api;

/**
 * 首页 / 剧场的专题入口卡。dramaCount 是可见成员数（已下架的剧不算）。
 * coverDramaId 是主视觉用的那部成员剧，前端拿它复用剧集封面组件（含本地兜底图）。
 */
public record CollectionBriefResp(
        long id,
        String name,
        String summary,
        long coverDramaId,
        String coverUrl,
        int dramaCount) {
}