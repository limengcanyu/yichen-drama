package com.yichen.drama.content.admin.api;

import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.api.Result;
import com.yichen.drama.content.admin.service.AdminCollectionService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 后台专题管理；全部要求后台令牌（AdminInterceptor 统一守卫）。 */
@RestController
@RequestMapping("/api/v1/admin/collections")
public class AdminCollectionController {

    private final AdminCollectionService collectionService;

    public AdminCollectionController(AdminCollectionService collectionService) {
        this.collectionService = collectionService;
    }

    @GetMapping
    public Result<PageResult<AdminCollectionBriefResp>> list(
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        return Result.ok(collectionService.list(status, keyword, safePage, safeSize));
    }

    @GetMapping("/{id}")
    public Result<AdminCollectionDetailResp> detail(@PathVariable long id) {
        return Result.ok(collectionService.detail(id));
    }

    @PostMapping
    public Result<Map<String, Long>> create(@Valid @RequestBody CreateCollectionReq req) {
        return Result.ok(Map.of("id", collectionService.create(req)));
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable long id, @Valid @RequestBody UpdateCollectionReq req) {
        collectionService.update(id, req);
        return Result.ok();
    }

    /** 整表替换成员，数组顺序即展示顺序。 */
    @PutMapping("/{id}/items")
    public Result<Void> replaceItems(@PathVariable long id, @Valid @RequestBody ReplaceCollectionItemsReq req) {
        collectionService.replaceItems(id, req.dramaIds());
        return Result.ok();
    }

    @PutMapping("/{id}/status")
    public Result<Void> changeStatus(@PathVariable long id, @Valid @RequestBody UpdateCollectionStatusReq req) {
        collectionService.changeStatus(id, req.status());
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable long id) {
        collectionService.delete(id);
        return Result.ok();
    }
}