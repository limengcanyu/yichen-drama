package com.yichen.drama.content.api;

/** 榜单一项：名次由后端给，前端不参与计算。 */
public record RankingItemResp(int rank, DramaBriefResp drama) {
}
