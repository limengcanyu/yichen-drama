package com.yichen.drama.content.admin.api;

import jakarta.validation.constraints.NotNull;

/** 专题上下架：0 草稿（下架） / 1 上架。 */
public record UpdateCollectionStatusReq(
        @NotNull(message = "status 不能为空") Integer status) {
}