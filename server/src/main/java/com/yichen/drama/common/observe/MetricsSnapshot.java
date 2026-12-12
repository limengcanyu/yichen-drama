package com.yichen.drama.common.observe;

import java.time.Instant;
import java.time.LocalDate;

/**
 * 某一刻的系统状态快照。指标接口直接返回它，告警规则也只看它。
 */
public record MetricsSnapshot(
        long httpTotal,
        long httpErrors,
        long httpSlow,
        int httpWindowMinutes,
        long transcodeTotal,
        long transcodeFailed,
        int transcodeWindowMinutes,
        Integer reconcileDiffs,
        LocalDate reconcileBizDate,
        Instant at) {

    public double httpErrorRate() {
        return httpTotal == 0 ? 0 : (double) httpErrors / httpTotal;
    }

    public double transcodeFailureRate() {
        return transcodeTotal == 0 ? 0 : (double) transcodeFailed / transcodeTotal;
    }
}