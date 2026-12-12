package com.yichen.drama.insight.admin;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.insight.admin.domain.PlayLogQueryRules;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("P6-04 播放明细查询口径")
class PlayLogQueryRulesTest {

    @Test
    @DisplayName("日期必填、顺序正确、跨度不超过 92 天")
    void requireRange() {
        assertThatThrownBy(() -> PlayLogQueryRules.requireRange(null, LocalDate.of(2026, 12, 12)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("请选择日期范围");
        assertThatThrownBy(() -> PlayLogQueryRules.requireRange(LocalDate.of(2026, 12, 12), null))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> PlayLogQueryRules.requireRange(
                LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 1)))
                .hasMessageContaining("不能晚于");

        // 92 天（含首尾）刚好合法，93 天拒绝
        LocalDate start = LocalDate.of(2026, 9, 12);
        PlayLogQueryRules.requireRange(start, start.plusDays(91));
        assertThatThrownBy(() -> PlayLogQueryRules.requireRange(start, start.plusDays(92)))
                .hasMessageContaining("92");
    }

    @Test
    @DisplayName("单日区间合法")
    void singleDay() {
        LocalDate day = LocalDate.of(2026, 12, 12);
        PlayLogQueryRules.requireRange(day, day);
    }

    @Test
    @DisplayName("导出上限 1 万行，超一行就拒绝")
    void requireExportable() {
        PlayLogQueryRules.requireExportable(PlayLogQueryRules.MAX_EXPORT_ROWS);
        assertThatThrownBy(() -> PlayLogQueryRules.requireExportable(PlayLogQueryRules.MAX_EXPORT_ROWS + 1))
                .hasMessageContaining("10000");
        assertThat(PlayLogQueryRules.MAX_EXPORT_ROWS).isEqualTo(10_000);
    }
}