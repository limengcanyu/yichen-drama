package com.yichen.drama.wallet;

import com.yichen.drama.wallet.domain.CoinRules;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CoinRulesTest {

    @Test
    @DisplayName("解锁业务号按 用户:集 拼，天然唯一")
    void unlockBizId() {
        assertThat(CoinRules.unlockBizId(7L, 42L)).isEqualTo("7:42");
    }

    @Test
    @DisplayName("价格空值与负数一律按 0 处理，不产生负扣款")
    void normalizePrice() {
        assertThat(CoinRules.normalizePrice(null)).isZero();
        assertThat(CoinRules.normalizePrice(-5L)).isZero();
        assertThat(CoinRules.normalizePrice(30L)).isEqualTo(30L);
    }

    @Test
    @DisplayName("免费集与 0 金币集都不算需要付费")
    void chargeable() {
        assertThat(CoinRules.chargeable(true, 30)).isFalse();
        assertThat(CoinRules.chargeable(false, 0)).isFalse();
        assertThat(CoinRules.chargeable(false, 30)).isTrue();
    }
}
