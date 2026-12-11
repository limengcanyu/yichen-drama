package com.yichen.drama.content.admin.api;

/** 后台分集行：运营要看到源片是否已传、转码到哪一步。 */
public record AdminEpisodeResp(
        long id,
        int no,
        String title,
        int durationSec,
        boolean free,
        long coinPrice,
        boolean hasSource,
        int status,
        String transcodeError,
        Long updatedAt) {
}