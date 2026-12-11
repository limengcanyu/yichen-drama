package com.yichen.drama.user.favorite.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** favorite=true 追剧，false 取消；重复提交同值视为幂等。 */
public record FavoriteToggleReq(
        @NotNull @Positive Long dramaId,
        boolean favorite) {
}
