package com.yichen.drama.content.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 详情响应的追剧标记：默认 false，补标记不改其它字段。 */
class DramaDetailRespTest {

    private DramaDetailResp sample() {
        return new DramaDetailResp(
                9301L, "隐婚总裁请签字", "yinshi", "落魄千金闪婚顶流", "简介",
                "https://cdn/cover.jpg", 3, 1200L,
                List.of(new EpisodeResp(1L, 1, "第1集", 120, true, 0, false)),
                false);
    }

    @Test
    @DisplayName("withFavorited 返回新实例，原对象不变")
    void withFavoritedReturnsNewInstance() {
        DramaDetailResp original = sample();
        DramaDetailResp marked = original.withFavorited(true);

        assertThat(marked).isNotSameAs(original);
        assertThat(original.favorited()).isFalse();
        assertThat(marked.favorited()).isTrue();
    }

    @Test
    @DisplayName("补标记时其它字段原样带过去")
    void withFavoritedKeepsOtherFields() {
        DramaDetailResp original = sample();
        DramaDetailResp marked = original.withFavorited(true);

        assertThat(marked.id()).isEqualTo(9301L);
        assertThat(marked.title()).isEqualTo("隐婚总裁请签字");
        assertThat(marked.slug()).isEqualTo("yinshi");
        assertThat(marked.heat()).isEqualTo(1200L);
        assertThat(marked.totalEpisodes()).isEqualTo(3);
        assertThat(marked.episodes()).hasSize(1);
        assertThat(marked.episodes().get(0).no()).isEqualTo(1);
    }

    @Test
    @DisplayName("把标记改回 false 也走新实例")
    void withFavoritedCanUnmark() {
        DramaDetailResp marked = sample().withFavorited(true);
        assertThat(marked.withFavorited(false).favorited()).isFalse();
    }
}
