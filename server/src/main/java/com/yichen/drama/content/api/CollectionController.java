package com.yichen.drama.content.api;

import com.yichen.drama.common.api.Result;
import com.yichen.drama.content.service.CollectionQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 专题只读接口，公网可访问，不需要登录。 */
@RestController
@RequestMapping("/api/v1/content/collections")
public class CollectionController {

    private final CollectionQueryService queryService;

    public CollectionController(CollectionQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping
    public Result<List<CollectionBriefResp>> list() {
        return Result.ok(queryService.listPublished());
    }

    @GetMapping("/{collectionId}")
    public Result<CollectionDetailResp> detail(@PathVariable long collectionId) {
        return Result.ok(queryService.detail(collectionId));
    }
}