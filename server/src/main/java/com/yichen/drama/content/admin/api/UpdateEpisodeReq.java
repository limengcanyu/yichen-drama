package com.yichen.drama.content.admin.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** 后台改集；只改传入的字段，null 表示不动。 */
public record UpdateEpisodeReq(
        @Size(max = 64, message = "集标题最长 64 字") String title,
        Boolean free,
        @Min(value = 0, message = "解锁金币不能为负") Long coinPrice) {
}