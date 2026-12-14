package com.yichen.drama.content.admin.api;

import jakarta.validation.constraints.NotNull;

import java.util.List;

/** 整表替换专题成员：数组顺序就是专题顺序，空数组表示清空。 */
public record ReplaceCollectionItemsReq(
        @NotNull(message = "dramaIds 不能为空") List<Long> dramaIds) {
}