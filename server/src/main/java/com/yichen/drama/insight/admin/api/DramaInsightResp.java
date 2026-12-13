package com.yichen.drama.insight.admin.api;

import java.util.List;

/** 单剧洞察：剧卡片 + 区间汇总 + 每日序列 + 分集到达率。口径见 P10-01。 */
public record DramaInsightResp(
        DramaCard drama,
        DramaInsightSummary summary,
        List<DramaDailyPoint> series,
        List<EpisodeInsight> episodes) {

    /** 头部卡片。coverUrl 是 15 分钟预签名地址，可能为空。 */
    public record DramaCard(long id, String title, String coverUrl, int status, int totalEpisodes,
                            int freeEpisodes) {
    }
}