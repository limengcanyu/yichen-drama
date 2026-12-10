package com.yichen.drama.content.api;

/** 列表项。coverUrl 由后端预签名生成，前端拿不到桶地址。 */
public record DramaBriefResp(
        long id,
        String title,
        String slug,
        String subtitle,
        String coverUrl,
        int totalEpisodes,
        long heat) {
}
