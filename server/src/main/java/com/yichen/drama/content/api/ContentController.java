package com.yichen.drama.content.api;

import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.api.Result;
import com.yichen.drama.common.auth.UserContext;
import com.yichen.drama.content.domain.RankingType;
import com.yichen.drama.content.service.ContentQueryService;
import com.yichen.drama.user.favorite.service.FavoriteService;
import com.yichen.drama.wallet.service.UnlockService;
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
    private final UnlockService unlockService;

    public ContentController(ContentQueryService contentQueryService, FavoriteService favoriteService,
                             UnlockService unlockService) {
        this.contentQueryService = contentQueryService;
        this.favoriteService = favoriteService;
        this.unlockService = unlockService;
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

    /** 字面量 /dramas/search 优先于 /dramas/{dramaId}，不会被当成 id 解析。 */
    @GetMapping("/dramas/search")
    public Result<PageResult<DramaBriefResp>> search(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return Result.ok(contentQueryService.searchDramas(keyword, PageParams.of(page, size, null)));
    }

    /** 剧场：每个分类露出前 N 部，一次给全；空分类不返回。 */
    @GetMapping("/theater")
    public Result<TheaterResp> theater(@RequestParam(required = false) Integer perCategory) {
        return Result.ok(contentQueryService.theater(perCategory));
    }

    /** 榜单：一次性给前 N 名，不分页。type 非法回落热播榜，limit 夹到 1–20。 */
    @GetMapping("/rankings")
    public Result<RankingsResp> rankings(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Integer limit) {
        return Result.ok(contentQueryService.rankings(RankingType.of(type), limit));
    }

    /** 详情页「猜你喜欢」：同分类优先，limit 夹到 1–12；剧不存在给空数组而不是 404。 */
    @GetMapping("/dramas/{dramaId}/related")
    public Result<List<DramaBriefResp>> related(@PathVariable long dramaId,
                                               @RequestParam(required = false) Integer limit) {
        return Result.ok(contentQueryService.related(dramaId, limit));
    }

    @GetMapping("/dramas/{dramaId}")
    public Result<DramaDetailResp> drama(@PathVariable long dramaId) {
        DramaDetailResp detail = contentQueryService.getDrama(dramaId);
        Long uid = UserContext.uid();
        // 未登录就是 false；内容域保持只读，不认识用户，标记由这里补
        DramaDetailResp marked = detail.withFavorited(favoriteService.isFavorited(uid, dramaId));
        if (uid != null) {
            // 已解锁的集不再显示锁，减少用户点进播放页才发现能看的次数
            marked = marked.withUnlocked(unlockService.unlockedEpisodeIds(uid,
                    detail.episodes().stream().map(EpisodeResp::id).toList()));
        }
        return Result.ok(marked);
    }
}