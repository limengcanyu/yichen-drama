package com.yichen.drama.media.playback.domain;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 播放会话在 Redis 里的值：`{playLogId}:{startedAtEpochMilli}`。
 * 带上 started_at 是为了续写时能直接命中分区，不用扫全部分区。
 */
public record PlaySession(long playLogId, long startedAtEpochMilli) {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    public static PlaySession parse(String raw) {
        if (raw == null) {
            return null;
        }
        int sep = raw.indexOf(':');
        if (sep <= 0) {
            return null;
        }
        try {
            return new PlaySession(Long.parseLong(raw.substring(0, sep)),
                    Long.parseLong(raw.substring(sep + 1)));
        } catch (NumberFormatException e) {
            // 脏值当没有会话处理，下一轮重新开一条
            return null;
        }
    }

    public String encode() {
        return playLogId + ":" + startedAtEpochMilli;
    }

    public LocalDateTime startedAt() {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(startedAtEpochMilli), ZONE);
    }
}