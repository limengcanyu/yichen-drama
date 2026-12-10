package com.yichen.drama.content.api;

public record EpisodeResp(
        long id,
        int no,
        String title,
        int durationSec,
        boolean free,
        long coinPrice) {
}
