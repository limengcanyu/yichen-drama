package com.yichen.drama.insight.admin.api;

import com.yichen.drama.media.playback.service.PlayLogArchiveService;

import java.util.List;

/** play_log 归档台账（P19-02）：最近若干次归档，成功与失败都列出来。 */
public record AdminArchiveResp(String month, String partition, String objectKey, long rowCount,
                               long byteSize, String sha256, String status, String failReason,
                               long createdAt) {

    public static AdminArchiveResp from(PlayLogArchiveService.ArchiveRow row) {
        return new AdminArchiveResp(row.month(), row.partition(), row.objectKey(), row.rowCount(),
                row.byteSize(), row.sha256(), row.status(), row.failReason(), row.createdAt());
    }

    public static List<AdminArchiveResp> from(List<PlayLogArchiveService.ArchiveRow> rows) {
        return rows.stream().map(AdminArchiveResp::from).toList();
    }
}