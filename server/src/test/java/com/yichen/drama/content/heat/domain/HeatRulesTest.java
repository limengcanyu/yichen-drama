package com.yichen.drama.content.heat.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class HeatRulesTest {

    @Test
    @DisplayName("权重：播放 1、完播 3、解锁 5")
    void weights() {
        assertThat(HeatRules.score(1, 0, 0)).isEqualTo(1);
        assertThat(HeatRules.score(0, 1, 0)).isEqualTo(3);
        assertThat(HeatRules.score(0, 0, 1)).isEqualTo(5);
        assertThat(HeatRules.score(1, 1, 1)).isEqualTo(9);
        assertThat(HeatRules.score(3, 2, 4)).isEqualTo(3 + 6 + 20);
    }

    @Test
    @DisplayName("负数按 0 算，不出现负分")
    void negatives() {
        assertThat(HeatRules.score(-5, -1, -2)).isZero();
    }

    @Test
    @DisplayName("第 0 天：历史不衰减，当日热度乘 3")
    void dayZero() {
        assertThat(HeatRules.hotScore(1200, 10, 0)).isEqualTo(1190 + 30);
    }

    @Test
    @DisplayName("每 7 天历史热度摊薄一半，当日热度不受衰减影响")
    void decay() {
        assertThat(HeatRules.hotScore(1200, 0, 7)).isEqualTo(600);
        assertThat(HeatRules.hotScore(1200, 0, 21)).isEqualTo(300);
        assertThat(HeatRules.hotScore(1200, 10, 7)).isEqualTo(595 + 30);
    }

    @Test
    @DisplayName("heat 小于当日热度时历史按 0，不出现负数")
    void todayLargerThanHeat() {
        assertThat(HeatRules.hotScore(5, 10, 3)).isEqualTo(30);
    }

    @Test
    @DisplayName("未来上线时间按第 0 天算")
    void futurePublish() {
        assertThat(HeatRules.hotScore(700, 0, -30)).isEqualTo(700);
    }

    @Test
    @DisplayName("结果不超过 int 上界")
    void clamps() {
        assertThat(HeatRules.hotScore(Long.MAX_VALUE / 4, 0, 0)).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    @DisplayName("Redis key 形状与文档一致")
    void keys() {
        LocalDate date = LocalDate.of(2026, 12, 11);
        assertThat(HeatRules.dailyKey(date)).isEqualTo("yc:v1:heat:drama:daily:20261211");
        assertThat(HeatRules.flushedKey(date)).isEqualTo("yc:v1:heat:drama:flushed:20261211");
        assertThat(HeatRules.finishDedupKey(date, 88, 930101))
                .isEqualTo("yc:v1:heat:finish:20261211:88:930101");
    }
}