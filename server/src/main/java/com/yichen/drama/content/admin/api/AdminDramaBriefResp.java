package com.yichen.drama.content.admin.api;

/** 后台剧列表行；含草稿与下线。 */
public record AdminDramaBriefResp(
        long id,
        String title,
        String slug,
        String coverUrl,
        Long categoryId,
        int totalEpisodes,
        int readyEpisodes,
        int status,
        Long publishedAt,
        Long updatedAt) {
}