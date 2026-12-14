package com.yichen.drama.content.admin.api;

/** 后台专题成员。带 dramaStatus，成员剧下架后后台要能看出来。 */
public record AdminCollectionItemResp(
        long dramaId,
        String title,
        String subtitle,
        String coverUrl,
        int dramaStatus,
        int sort) {
}