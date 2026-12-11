package com.yichen.drama.content.admin.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 后台建剧；分类可后配，先允许为空。 */
public record CreateDramaReq(
        @NotBlank(message = "剧名不能为空") @Size(max = 64, message = "剧名最长 64 字") String title,
        @Size(max = 128, message = "卖点最长 128 字") String subtitle,
        Long categoryId,
        @Size(max = 2000, message = "简介最长 2000 字") String description) {
}