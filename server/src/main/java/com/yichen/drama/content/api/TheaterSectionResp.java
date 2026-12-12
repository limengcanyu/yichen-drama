package com.yichen.drama.content.api;

import java.util.List;

/** 剧场的一个分类区块：分类 + 该分类的上线剧总数 + 前 N 部。 */
public record TheaterSectionResp(CategoryResp category, long total, List<DramaBriefResp> dramas) {
}
