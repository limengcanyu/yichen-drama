package com.yichen.drama.media.playback.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("P19-02 归档命名规则")
class PlayLogArchiveRulesTest {

    @Test
    @DisplayName("月份标签与分区名一致，个位数月份不补错位")
    void names_shouldMatchPartition() {
        assertThat(PlayLogArchiveRules.monthLabel(YearMonth.of(2026, 6))).isEqualTo("2026-06");
        assertThat(PlayLogArchiveRules.partitionName(YearMonth.of(2026, 6))).isEqualTo("p202606");
        assertThat(PlayLogArchiveRules.partitionName(YearMonth.of(2027, 11))).isEqualTo("p202711");
    }

    @Test
    @DisplayName("对象 key：前缀去尾斜杠，空前缀回落到默认目录")
    void objectKey_shouldNormalizePrefix() {
        YearMonth month = YearMonth.of(2026, 6);
        assertThat(PlayLogArchiveRules.objectKey("archive/play_log/", month, 1000))
                .isEqualTo("archive/play_log/p202606/1000.ndjson.gz");
        assertThat(PlayLogArchiveRules.objectKey("  ", month, 2000))
                .isEqualTo("archive/play_log/p202606/2000.ndjson.gz");
        assertThat(PlayLogArchiveRules.objectKey(null, month, 3000))
                .isEqualTo("archive/play_log/p202606/3000.ndjson.gz");
    }

    @Test
    @DisplayName("失败摘要截到 500 字，且把换行压成空格")
    void shortReason_shouldTruncate() {
        String reason = PlayLogArchiveRules.shortReason(
                new IllegalStateException("上传失败\n  key 非法 " + "x".repeat(600)));
        assertThat(reason).startsWith("IllegalStateException: 上传失败 key 非法");
        assertThat(reason.length()).isLessThanOrEqualTo(500);
        assertThat(reason).doesNotContain("\n");
    }

    @Test
    @DisplayName("没有 message 时用类名，不返回 null")
    void shortReason_shouldFallbackToClassName() {
        assertThat(PlayLogArchiveRules.shortReason(new RuntimeException()))
                .isEqualTo("RuntimeException");
    }
}