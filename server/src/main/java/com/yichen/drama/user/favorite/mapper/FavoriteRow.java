package com.yichen.drama.user.favorite.mapper;

import java.time.LocalDateTime;

/** 追剧列表的分页投影：只带排序用的收藏时间，剧信息另外批量取。 */
public class FavoriteRow {

    private Long dramaId;
    private LocalDateTime favoritedAt;

    public Long getDramaId() {
        return dramaId;
    }

    public void setDramaId(Long dramaId) {
        this.dramaId = dramaId;
    }

    public LocalDateTime getFavoritedAt() {
        return favoritedAt;
    }

    public void setFavoritedAt(LocalDateTime favoritedAt) {
        this.favoritedAt = favoritedAt;
    }
}
