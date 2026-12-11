package com.yichen.drama.content.api;

import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.api.Result;
import com.yichen.drama.common.auth.UserContext;
import com.yichen.drama.content.service.ContentQueryService;
import com.yichen.drama.user.favorite.service.FavoriteService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 内容只读接口，公网可访问，不需要登录。 */
@RestController
@RequestMapping("/api/v1/content")
public class ContentController {

    private final ContentQueryService contentQueryService;
    private final FavoriteService favoriteService;

    public ContentController(ContentQueryService contentQueryService, FavoriteService favoriteService) {
        this.contentQueryService = contentQueryService;
        this.favoriteService = favoriteService;
    }

    @GetMapping("/categories")
    public Result<List<CategoryResp>> categories() {
        return Result.ok(contentQueryService.listCategories());
    }

    @GetMapping("/dramas")
    public Result<PageResult<DramaBriefResp>> dramas(
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return Result.ok(contentQueryService.listDramas(categoryId, PageParams.of(page, size, sort)));
    }

    @GetMapping("/dramas/{dramaId}")
    public Result<DramaDetailResp> drama(@PathVariable long dramaId) {
        DramaDetailResp detail = contentQueryService.getDrama(dramaId);
        // 未登录就是 false；内容域保持只读，不认识用户，标记由这里补
        return Result.ok(detail.withFavorited(
                favoriteService.isFavorited(UserContext.uid(), dramaId)));
    }
}