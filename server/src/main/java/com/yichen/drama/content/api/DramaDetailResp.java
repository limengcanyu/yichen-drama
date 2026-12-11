package com.yichen.drama.content.api;

import java.util.List;

public record DramaDetailResp(
        long id,
        String title,
        String slug,
        String subtitle,
        String description,
        String coverUrl,
        int totalEpisodes,
        long heat,
        List<EpisodeResp> episodes,
        boolean favorited) {

    /** 内容域只负责内容，追剧标记由上层补；返回新实例，不改原对象 */
    public DramaDetailResp withFavorited(boolean value) {
        return new DramaDetailResp(id, title, slug, subtitle, description, coverUrl,
                totalEpisodes, heat, episodes, value);
    }

    /** 已解锁的集不再显示锁；同样返回新实例 */
    public DramaDetailResp withUnlocked(java.util.Set<Long> unlockedEpisodeIds) {
        if (unlockedEpisodeIds == null || unlockedEpisodeIds.isEmpty()) {
            return this;
        }
        java.util.List<EpisodeResp> marked = episodes.stream()
                .map(e -> unlockedEpisodeIds.contains(e.id())
                        ? new EpisodeResp(e.id(), e.no(), e.title(), e.durationSec(),
                        e.free(), e.coinPrice(), false)
                        : e)
                .toList();
        return new DramaDetailResp(id, title, slug, subtitle, description, coverUrl,
                totalEpisodes, heat, marked, favorited);
    }
}
