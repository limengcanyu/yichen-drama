package com.yichen.drama.content.admin.api;

import java.time.LocalDateTime;

/** 后台专题列表项。coverUrl 与 H5 同源（签名地址），便于后台预览专题卡。 */
public record AdminCollectionBriefResp(
        long id,
        String name,
        String summary,
        int status,
        Long coverDramaId,
        int dramaCount,
        String coverUrl,
        LocalDateTime updatedAt) {
}