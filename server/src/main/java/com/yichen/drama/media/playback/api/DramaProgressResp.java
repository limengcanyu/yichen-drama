package com.yichen.drama.media.playback.api;

/** 详情页选集标记用：某部剧最近一次观看落在哪一集、看到多少。 */
public record DramaProgressResp(
        long dramaId,
        int episodeNo,
        int positionSec,
        int percent,
        boolean finished) {
}