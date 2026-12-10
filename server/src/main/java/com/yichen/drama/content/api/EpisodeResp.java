package com.yichen.drama.content.api;

/** locked 为 true 表示当前用户看不了，P4 起由解锁记录决定，现在等于「不是免费集」。 */
public record EpisodeResp(
        long id,
        int no,
        String title,
        int durationSec,
        boolean free,
        long coinPrice,
        boolean locked) {
}
