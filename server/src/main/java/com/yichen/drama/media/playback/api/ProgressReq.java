package com.yichen.drama.media.playback.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ProgressReq(
        @NotNull(message = "剧 ID 不能为空") Long dramaId,
        @NotNull(message = "集号不能为空") @Min(value = 1, message = "集号从 1 开始") Integer episodeNo,
        @NotNull(message = "播放位置不能为空") @Min(value = 0, message = "播放位置不能为负") Integer positionSec,
        @Min(value = 0, message = "时长不能为负") Integer durationSec) {

    public int durationOrZero() {
        return durationSec == null ? 0 : durationSec;
    }
}
