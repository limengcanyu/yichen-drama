package com.yichen.drama.content.api;

/** 列表项。coverUrl 由后端预签名生成，前端拿不到桶地址。
 *
 * <p>heat 是「对外展示的热度」，取的是排序分 hot_score（随播放衰减重算），
 * 不是库里的累计值 drama.heat —— 卡片上的数字必须和列表顺序一致，
 * 否则用户会看到 800 排在 1213 前面（见 P9-07 补记「热度与顺序同源」）。
 */
public record DramaBriefResp(
        long id,
        String title,
        String slug,
        String subtitle,
        String coverUrl,
        int totalEpisodes,
        long heat) {
}
