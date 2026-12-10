package com.yichen.drama.content.api;

import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.api.Result;
import com.yichen.drama.content.service.ContentQueryService;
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

    public ContentController(ContentQueryService contentQueryService) {
        this.contentQueryService = contentQueryService;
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
        return Result.ok(contentQueryService.getDrama(dramaId));
    }
}