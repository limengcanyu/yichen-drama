package com.yichen.drama.insight.admin.api;

/** 后台播放明细行；手机号只给脱敏值，已注销用户为空。 */
public record AdminPlayLogResp(
        long id,
        long uid,
        String phone,
        long dramaId,
        String dramaTitle,
        int episodeNo,
        long startedAt,
        long lastAt,
        int maxPositionSec,
        int durationSec,
        boolean finished) {
}