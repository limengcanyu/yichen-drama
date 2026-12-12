package com.yichen.drama.media.playback.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** 分区名与维护规则，纯函数，不依赖容器。 */
class PlayLogPartitionRulesTest {

    @Test
    @DisplayName("分区名与上界：跨年也连续")
    void nameAndBound() {
        assertThat(PlayLogPartitionRules.name(YearMonth.of(2026, 12))).isEqualTo("p202612");
        assertThat(PlayLogPartitionRules.name(YearMonth.of(2027, 1))).isEqualTo("p202701");
        assertThat(PlayLogPartitionRules.upperBound(YearMonth.of(2026, 12)))
                .isEqualTo("2027-01-01 00:00:00.000");
        assertThat(PlayLogPartitionRules.upperBound(YearMonth.of(2027, 12)))
                .isEqualTo("2028-01-01 00:00:00.000");
    }

    @Test
    @DisplayName("解析：合法名给出年月，pmax 与脏名返回空")
    void parse() {
        assertThat(PlayLogPartitionRules.parse("p202612")).isEqualTo(YearMonth.of(2026, 12));
        assertThat(PlayLogPartitionRules.parse("pmax")).isNull();
        assertThat(PlayLogPartitionRules.parse("p202613")).isNull();
        assertThat(PlayLogPartitionRules.parse("p2026")).isNull();
        assertThat(PlayLogPartitionRules.parse(null)).isNull();
    }

    @Test
    @DisplayName("缺哪些未来分区：跳过已有的，按时间升序")
    void missingAhead() {
        Set<String> existing = new LinkedHashSet<>(List.of("p202612", "p202701", "pmax"));

        List<YearMonth> missing = PlayLogPartitionRules.missingAhead(existing,
                YearMonth.of(2026, 12), 3);

        assertThat(missing).containsExactly(YearMonth.of(2027, 2), YearMonth.of(2027, 3));
    }

    @Test
    @DisplayName("一个都不缺时返回空")
    void missingAheadNone() {
        Set<String> existing = new LinkedHashSet<>(List.of("p202612", "p202701", "p202702", "pmax"));
        assertThat(PlayLogPartitionRules.missingAhead(existing, YearMonth.of(2026, 12), 2)).isEmpty();
    }

    @Test
    @DisplayName("过期分区：整月都早于保留窗口才删")
    void expired() {
        Set<String> existing = new LinkedHashSet<>(
                List.of("p202605", "p202606", "p202607", "p202612", "pmax"));

        assertThat(PlayLogPartitionRules.expired(existing, YearMonth.of(2026, 12), 6))
                .containsExactly("p202605");
    }

    @Test
    @DisplayName("过期分区：保留 1 个月时只删两个月前的")
    void expiredKeepsLastMonth() {
        // 保留 1 个月 = 上月 + 当月；10 月整月都在窗口外
        Set<String> existing = new LinkedHashSet<>(
                List.of("p202610", "p202611", "p202612", "pmax"));

        assertThat(PlayLogPartitionRules.expired(existing, YearMonth.of(2026, 12), 1))
                .containsExactly("p202610");
    }

    @Test
    @DisplayName("过期分区：跨年边界算得对")
    void expiredAcrossYear() {
        Set<String> existing = new LinkedHashSet<>(
                List.of("p202607", "p202608", "p202702", "pmax"));

        // 2027-02 往前 6 个月是 2026-08，p202607 整月都在窗口外
        assertThat(PlayLogPartitionRules.expired(existing, YearMonth.of(2027, 2), 6))
                .containsExactly("p202607");
    }

    @Test
    @DisplayName("过期分区：pmax 与非法名永远不删")
    void expiredNeverTouchesPmax() {
        Set<String> existing = new LinkedHashSet<>(List.of("pmax", "weird", "p202001"));
        assertThat(PlayLogPartitionRules.expired(existing, YearMonth.of(2026, 12), 6))
                .containsExactly("p202001");
    }

    @Test
    @DisplayName("健康判定：pmax 缺失、pmax 有数据、未来缺分区，三种都要报")
    void health() {
        Set<String> full = new LinkedHashSet<>(List.of("p202612", "p202701", "p202702", "p202703", "pmax"));
        YearMonth now = YearMonth.of(2026, 12);

        PlayLogPartitionRules.Health ok = PlayLogPartitionRules.health(full, now, 3, false);
        assertThat(ok.healthy()).isTrue();
        assertThat(ok.missing()).isEmpty();

        PlayLogPartitionRules.Health leaked = PlayLogPartitionRules.health(full, now, 3, true);
        assertThat(leaked.healthy()).isFalse();
        assertThat(leaked.pmaxHasData()).isTrue();

        Set<String> noPmax = new LinkedHashSet<>(List.of("p202612", "p202701", "p202702", "p202703"));
        assertThat(PlayLogPartitionRules.health(noPmax, now, 3, false).healthy()).isFalse();

        Set<String> gap = new LinkedHashSet<>(List.of("p202612", "p202701", "pmax"));
        PlayLogPartitionRules.Health missing = PlayLogPartitionRules.health(gap, now, 3, false);
        assertThat(missing.healthy()).isFalse();
        assertThat(missing.missing()).containsExactly(YearMonth.of(2027, 2), YearMonth.of(2027, 3));
    }
}
