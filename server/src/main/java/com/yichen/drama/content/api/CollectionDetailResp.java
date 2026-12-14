package com.yichen.drama.content.api;

import java.util.List;

/** 专题页：剧按运营顺序给全，不再分页（成员上限 30）。 */
public record CollectionDetailResp(
        long id,
        String name,
        String summary,
        List<DramaBriefResp> dramas) {
}