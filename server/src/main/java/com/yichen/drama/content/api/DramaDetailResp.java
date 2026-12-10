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
        List<EpisodeResp> episodes) {
}
