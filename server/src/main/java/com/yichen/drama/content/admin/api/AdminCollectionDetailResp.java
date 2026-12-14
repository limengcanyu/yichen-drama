package com.yichen.drama.content.admin.api;

import java.util.List;

/** 后台专题详情：成员按运营顺序，不论剧是否已下架。 */
public record AdminCollectionDetailResp(
        long id,
        String name,
        String summary,
        Long coverDramaId,
        int sort,
        int status,
        List<AdminCollectionItemResp> items) {
}