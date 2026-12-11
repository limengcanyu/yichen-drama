package com.yichen.drama.content.admin.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 后台建集；免费集不收金币，付费集单价从 1 起。 */
public record CreateEpisodeReq(
        @NotNull(message = "集号不能为空") @Min(value = 1, message = "集号从 1 开始")
        @Max(value = 9999, message = "集号最大 9999") Integer no,
        @Size(max = 64, message = "集标题最长 64 字") String title,
        boolean free,
        @Min(value = 0, message = "解锁金币不能为负") Long coinPrice) {
}