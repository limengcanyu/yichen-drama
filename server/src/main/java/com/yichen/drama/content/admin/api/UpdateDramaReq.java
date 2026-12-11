package com.yichen.drama.content.admin.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 后台改剧；字段全部覆盖式提交，不传即清空（与详情页表单一致）。 */
public record UpdateDramaReq(
        @NotBlank(message = "剧名不能为空") @Size(max = 64, message = "剧名最长 64 字") String title,
        @Size(max = 128, message = "卖点最长 128 字") String subtitle,
        Long categoryId,
        @Size(max = 2000, message = "简介最长 2000 字") String description) {
}