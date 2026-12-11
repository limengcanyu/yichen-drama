package com.yichen.drama.user.favorite.api;

/** 我的追剧列表项；封面是 15 分钟临时地址，失败为 null */
public record FavoriteItemResp(
        long dramaId,
        String title,
        String subtitle,
        String coverUrl,
        int totalEpisodes,
        long heat,
        long favoritedAt) {
}
