package com.yichen.drama.media.play.api;

import java.time.Instant;
import java.util.List;

public record PlayInfoResp(
        long dramaId,
        int episodeNo,
        String masterUrl,
        String token,
        long expiresAt,
        List<String> profiles) {
}