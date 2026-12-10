package com.yichen.drama.content.api;

import com.yichen.drama.content.domain.DramaSort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PageParamsTest {

    @Test
    @DisplayName("正常入参原样保留")
    void of_shouldKeepValidInput() {
        PageParams params = PageParams.of(2, 30, "new");

        assertThat(params.page()).isEqualTo(2);
        assertThat(params.size()).isEqualTo(30);
        assertThat(params.sort()).isEqualTo(DramaSort.NEW);
    }

    @Test
    @DisplayName("页码越界夹到 1，size 越界夹到 1~50")
    void of_shouldClampOutOfRange() {
        assertThat(PageParams.of(0, 0, null).page()).isEqualTo(1);
        assertThat(PageParams.of(-5, -1, null).size()).isEqualTo(PageParams.DEFAULT_SIZE);
        assertThat(PageParams.of(1, 1000, null).size()).isEqualTo(PageParams.MAX_SIZE);
        assertThat(PageParams.of(null, null, null))
                .isEqualTo(new PageParams(1, PageParams.DEFAULT_SIZE, DramaSort.HOT));
    }

    @Test
    @DisplayName("非法排序回落 hot，绝不把原始串透传给 SQL")
    void of_shouldFallbackUnknownSort() {
        assertThat(PageParams.of(1, 20, "hot_score desc; drop table drama").sort()).isEqualTo(DramaSort.HOT);
        assertThat(PageParams.of(1, 20, "random").sort()).isEqualTo(DramaSort.HOT);
        assertThat(PageParams.of(1, 20, "  NEW ").sort()).isEqualTo(DramaSort.NEW);
    }
}