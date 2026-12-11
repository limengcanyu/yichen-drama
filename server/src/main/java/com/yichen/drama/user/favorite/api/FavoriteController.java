package com.yichen.drama.user.favorite.api;

import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.api.Result;
import com.yichen.drama.common.auth.RequireLogin;
import com.yichen.drama.common.auth.UserContext;
import com.yichen.drama.content.api.PageParams;
import com.yichen.drama.user.favorite.service.FavoriteService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 追剧收藏，全部需要登录。 */
@RestController
@RequestMapping("/api/v1/user/favorites")
public class FavoriteController {

    private final FavoriteService favoriteService;

    public FavoriteController(FavoriteService favoriteService) {
        this.favoriteService = favoriteService;
    }

    @RequireLogin
    @PostMapping
    public Result<FavoriteToggleResp> toggle(@Valid @RequestBody FavoriteToggleReq req) {
        FavoriteService.ToggleResult result =
                favoriteService.toggle(UserContext.requireUid(), req.dramaId(), req.favorite());
        return Result.ok(new FavoriteToggleResp(result.favorited(), result.total()));
    }

    @RequireLogin
    @GetMapping
    public Result<PageResult<FavoriteItemResp>> list(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return Result.ok(favoriteService.list(UserContext.requireUid(),
                PageParams.of(page, size, null)));
    }
}
