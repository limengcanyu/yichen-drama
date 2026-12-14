package com.yichen.drama.content.api;

/** 首页 / 剧场的专题入口卡。dramaCount 是可见成员数（已下架的剧不算）。 */
public record CollectionBriefResp(
        long id,
        String name,
        String summary,
        String coverUrl,
        int dramaCount) {
}