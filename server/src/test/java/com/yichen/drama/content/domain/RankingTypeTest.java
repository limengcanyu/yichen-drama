package com.yichen.drama.content.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("榜单类型解析")
class RankingTypeTest {

    @Test
    @DisplayName("空值与非法值回落热播榜")
    void invalidFallsBackToHot() {
        assertThat(RankingType.of(null)).isEqualTo(RankingType.HOT);
        assertThat(RankingType.of("  ")).isEqualTo(RankingType.HOT);
        assertThat(RankingType.of("rising")).isEqualTo(RankingType.HOT);
        assertThat(RankingType.of("HOT")).isEqualTo(RankingType.HOT);
    }

    @Test
    @DisplayName("识别新剧榜并容忍首尾空白与大小写")
    void acceptsNew() {
        assertThat(RankingType.of("new")).isEqualTo(RankingType.NEW);
        assertThat(RankingType.of(" NEW ")).isEqualTo(RankingType.NEW);
    }

    @Test
    @DisplayName("key 与中文标题成对出现")
    void keysAndTitles() {
        assertThat(RankingType.HOT.key()).isEqualTo("hot");
        assertThat(RankingType.HOT.title()).isEqualTo("热播榜");
        assertThat(RankingType.NEW.key()).isEqualTo("new");
        assertThat(RankingType.NEW.title()).isEqualTo("新剧榜");
    }
}
