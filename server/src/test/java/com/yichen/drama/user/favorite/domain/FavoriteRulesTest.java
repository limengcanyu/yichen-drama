package com.yichen.drama.user.favorite.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FavoriteRulesTest {

    @Test
    @DisplayName("未到上限时可以加")
    void canAddBelowLimit() {
        assertThat(FavoriteRules.canAdd(0, false)).isTrue();
        assertThat(FavoriteRules.canAdd(499, false)).isTrue();
    }

    @Test
    @DisplayName("满 500 部就不能再加")
    void cannotAddAtLimit() {
        assertThat(FavoriteRules.canAdd(500, false)).isFalse();
        assertThat(FavoriteRules.canAdd(501, false)).isFalse();
    }

    @Test
    @DisplayName("已经在追的剧不受上限影响（重新点亮不算新增）")
    void alreadyFavoritedIgnoresLimit() {
        assertThat(FavoriteRules.canAdd(500, true)).isTrue();
    }

    @Test
    @DisplayName("软删标记：追=0，取消=1")
    void deletedFlag() {
        assertThat(FavoriteRules.deletedFlag(true)).isZero();
        assertThat(FavoriteRules.deletedFlag(false)).isEqualTo(1);
    }

    @Test
    @DisplayName("上限与业务规则文档一致")
    void limitMatchesDoc() {
        assertThat(FavoriteRules.MAX_PER_USER).isEqualTo(500);
    }
}
