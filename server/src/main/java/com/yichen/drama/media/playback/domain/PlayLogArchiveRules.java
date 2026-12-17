package com.yichen.drama.media.playback.domain;

import java.time.YearMonth;
import java.time.format.DateTimeFormatter;

/**
 * 归档命名规则，纯函数：月份 → 台账标签 / 对象 key / 文件名。
 *
 * <p>key 里带毫秒时间戳而不是固定名，是为了让每次重试都写新对象、台账不指向被覆盖的内容（P19-02 D-05）。
 */
public final class PlayLogArchiveRules {

    public static final String STATUS_SUCCEEDED = "SUCCEEDED";
    public static final String STATUS_FAILED = "FAILED";

    private static final DateTimeFormatter LABEL = DateTimeFormatter.ofPattern("yyyy-MM");

    private PlayLogArchiveRules() {
    }

    /** 台账里的月份标签，如 2026-06 */
    public static String monthLabel(YearMonth month) {
        return month.format(LABEL);
    }

    /** 分区名，与 PlayLogPartitionRules 保持一致 */
    public static String partitionName(YearMonth month) {
        return PlayLogPartitionRules.name(month);
    }

    /** archive/play_log/p202606/1797043200000.ndjson.gz */
    public static String objectKey(String prefix, YearMonth month, long epochMillis) {
        String clean = prefix == null || prefix.isBlank() ? "archive/play_log" : prefix.replaceAll("/+$", "");
        return clean + "/" + partitionName(month) + "/" + epochMillis + ".ndjson.gz";
    }

    /** 失败原因截断：台账列只有 500 字，完整栈在日志里 */
    public static String shortReason(Throwable e) {
        String name = e.getClass().getSimpleName();
        String msg = e.getMessage() == null ? "" : e.getMessage().replaceAll("\\s+", " ").trim();
        String reason = msg.isEmpty() ? name : name + ": " + msg;
        return reason.length() <= 500 ? reason : reason.substring(0, 500);
    }
}