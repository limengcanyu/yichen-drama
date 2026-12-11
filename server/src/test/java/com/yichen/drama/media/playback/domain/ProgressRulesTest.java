package com.yichen.drama.media.playback.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProgressRulesTest {

    @Test
    @DisplayName("新位置大于旧位置时前进")
    void advances() {
        var merged = ProgressRules.merge(10, false, 42, 120);

        assertThat(merged.positionSec()).isEqualTo(42);
        assertThat(merged.finished()).isFalse();
    }

    @Test
    @DisplayName("回看、重复、乱序上报都不会把进度改小")
    void neverGoesBack() {
        assertThat(ProgressRules.merge(42, false, 10, 120).positionSec()).isEqualTo(42);
        assertThat(ProgressRules.merge(42, false, 0, 120).positionSec()).isEqualTo(42);
    }

    @Test
    @DisplayName("位置夹到 [0, 时长]")
    void clamps() {
        assertThat(ProgressRules.merge(0, false, -5, 120).positionSec()).isZero();
        assertThat(ProgressRules.merge(0, false, 500, 120).positionSec()).isEqualTo(120);
    }

    @Test
    @DisplayName("时长为 0 时不夹上限，按上报值走")
    void unknownDuration() {
        assertThat(ProgressRules.merge(0, false, 500, 0).positionSec()).isEqualTo(500);
        assertThat(ProgressRules.merge(0, false, 500, 0).finished()).isFalse();
    }

    @Test
    @DisplayName("达到 90% 算看完，已看完不回退")
    void finished() {
        assertThat(ProgressRules.merge(0, false, 108, 120).finished()).isTrue();
        assertThat(ProgressRules.merge(0, false, 107, 120).finished()).isFalse();
        assertThat(ProgressRules.merge(120, true, 10, 120).finished()).isTrue();
    }

    @Test
    @DisplayName("单次完播判定：只看本次位置，不受历史影响")
    void isFinishedIgnoresHistory() {
        assertThat(ProgressRules.isFinished(108, 120)).isTrue();
        assertThat(ProgressRules.isFinished(107, 120)).isFalse();
        assertThat(ProgressRules.isFinished(999, 120)).isTrue();
        assertThat(ProgressRules.isFinished(10, 0)).isFalse();
        assertThat(ProgressRules.isFinished(-5, 120)).isFalse();
    }

    @Test
    @DisplayName("看完从头播，未看完从上次位置续播")
    void resume() {
        assertThat(ProgressRules.resumeAt(42, 120, false)).isEqualTo(42);
        assertThat(ProgressRules.resumeAt(120, 120, true)).isZero();
        assertThat(ProgressRules.resumeAt(110, 120, false)).isZero();
        assertThat(ProgressRules.resumeAt(-3, 0, false)).isZero();
    }
}
