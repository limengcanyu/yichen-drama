package com.yichen.drama.media.playback.api;

public record HistoryItemResp(
        long dramaId,
        String title,
        String coverUrl,
        int episodeNo,
        int positionSec,
        int durationSec,
        int percent,
        boolean finished,
        long watchedAt) {
}
