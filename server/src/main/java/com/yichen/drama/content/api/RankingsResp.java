package com.yichen.drama.content.api;

import java.util.List;

/** 榜单快照。items 为空表示榜单还没有内容（冷启动），不是错误。 */
public record RankingsResp(String type, String title, List<RankingItemResp> items) {
}
