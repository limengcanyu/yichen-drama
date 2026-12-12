package com.yichen.drama.insight.admin.api;

import com.yichen.drama.media.playback.service.PlayLogPartitionService;

import java.util.List;

/**
 * play_log 分区状态（P6-06）。
 *
 * <p>{@code healthy} 是三个条件的合取：pmax 存在、pmax 为空、未来 aheadMonths 个月分区齐全。
 * 前端只认这一个布尔，异常时再看具体是哪种，不要把判定逻辑复制一份到页面里。
 */
public record AdminPartitionResp(String table, List<String> existing, List<String> missing,
                                 boolean pmaxPresent, boolean pmaxHasData,
                                 int aheadMonths, int retentionMonths,
                                 boolean healthy, long checkedAt) {

    public static AdminPartitionResp from(PlayLogPartitionService.Snapshot snapshot) {
        return new AdminPartitionResp("play_log", snapshot.existing(), snapshot.missing(),
                snapshot.pmaxPresent(), snapshot.pmaxHasData(), snapshot.aheadMonths(),
                snapshot.retentionMonths(), snapshot.healthy(), snapshot.checkedAt());
    }
}