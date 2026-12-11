package com.yichen.drama.content.admin.api;

import java.util.List;

/** 后台剧详情：比前台多草稿/下线、全部分集状态与转码失败信息。 */
public record AdminDramaDetailResp(
        long id,
        String title,
        String slug,
        String subtitle,
        Long categoryId,
        String coverKey,
        String coverUrl,
        String description,
        int totalEpisodes,
        int status,
        Long publishedAt,
        Long updatedAt,
        List<AdminEpisodeResp> episodes) {
}