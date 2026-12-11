package com.yichen.drama.wallet.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** 解锁请求：按「剧 + 集号」定位，和播放接口同口径 */
public record UnlockReq(
        @NotNull Long dramaId,
        @NotNull @Min(1) @Max(9999) Integer episodeNo) {
}
