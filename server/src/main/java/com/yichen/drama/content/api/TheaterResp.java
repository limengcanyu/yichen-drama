package com.yichen.drama.content.api;

import java.util.List;

/** 剧场聚合：只含有上线剧的分类，顺序按 category.sort。 */
public record TheaterResp(int perCategory, List<TheaterSectionResp> sections) {
}
