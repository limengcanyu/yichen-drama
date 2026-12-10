package com.yichen.drama.media.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TranscodeStatusTest {

    @Test
    @DisplayName("合法迁移：待处理→处理中→成功/失败，处理中可回队列")
    void shouldAllowExpectedTransitions() {
        assertThat(TranscodeStatus.PENDING.canTransitTo(TranscodeStatus.RUNNING)).isTrue();
        assertThat(TranscodeStatus.RUNNING.canTransitTo(TranscodeStatus.SUCCESS)).isTrue();
        assertThat(TranscodeStatus.RUNNING.canTransitTo(TranscodeStatus.FAILED)).isTrue();
        assertThat(TranscodeStatus.RUNNING.canTransitTo(TranscodeStatus.PENDING)).isTrue();
    }

    @Test
    @DisplayName("非法迁移：终态不可再变，待处理不能直接成功")
    void shouldRejectIllegalTransitions() {
        assertThat(TranscodeStatus.SUCCESS.canTransitTo(TranscodeStatus.RUNNING)).isFalse();
        assertThat(TranscodeStatus.FAILED.canTransitTo(TranscodeStatus.PENDING)).isFalse();
        assertThat(TranscodeStatus.PENDING.canTransitTo(TranscodeStatus.SUCCESS)).isFalse();
    }

    @Test
    @DisplayName("重试策略：次数用完才终结")
    void retryPolicy_shouldStopAtMaxRetry() {
        assertThat(RetryPolicy.afterFailure(0, 3)).isEqualTo(TranscodeStatus.PENDING);
        assertThat(RetryPolicy.afterFailure(1, 3)).isEqualTo(TranscodeStatus.PENDING);
        assertThat(RetryPolicy.afterFailure(2, 3)).isEqualTo(TranscodeStatus.FAILED);
        assertThat(RetryPolicy.afterFailure(0, 1)).isEqualTo(TranscodeStatus.FAILED);
    }

    @Test
    @DisplayName("负数重试上限属于配置错误")
    void retryPolicy_shouldRejectNegativeMax() {
        assertThatThrownBy(() -> RetryPolicy.afterFailure(0, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}