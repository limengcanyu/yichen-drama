package com.yichen.drama.content.admin.api;

import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.api.Result;
import com.yichen.drama.content.admin.service.AdminContentService;
import com.yichen.drama.content.admin.service.AdminMediaService;
import com.yichen.drama.content.admin.service.ContentDeleteService;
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

/** 后台剧管理与上下架；全部要求后台令牌（AdminInterceptor 统一守卫）。 */
@RestController
@RequestMapping("/api/v1/admin/dramas")
public class AdminDramaController {

    private final AdminContentService contentService;
    private final AdminMediaService mediaService;
    private final ContentDeleteService deleteService;

    public AdminDramaController(AdminContentService contentService, AdminMediaService mediaService,
                                ContentDeleteService deleteService) {
        this.contentService = contentService;
        this.mediaService = mediaService;
        this.deleteService = deleteService;
    }

    @GetMapping
    public Result<PageResult<AdminDramaBriefResp>> list(
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        return Result.ok(contentService.listDramas(status, keyword, safePage, safeSize));
    }

    @GetMapping("/{id}")
    public Result<AdminDramaDetailResp> detail(@PathVariable long id) {
        return Result.ok(contentService.detail(id));
    }

    @PostMapping
    public Result<Map<String, Long>> create(@Valid @RequestBody CreateDramaReq req) {
        return Result.ok(Map.of("id", contentService.createDrama(req)));
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable long id, @Valid @RequestBody UpdateDramaReq req) {
        contentService.updateDrama(id, req);
        return Result.ok();
    }

    @PostMapping("/{id}/cover-ticket")
    public Result<UploadTicketResp> coverTicket(@PathVariable long id,
                                                @Valid @RequestBody UploadTicketReq req) {
        return Result.ok(mediaService.coverTicket(id, req.contentType(), req.ext()));
    }

    @PostMapping("/{id}/cover-uploaded")
    public Result<Void> coverUploaded(@PathVariable long id, @Valid @RequestBody UploadedReq req) {
        mediaService.coverUploaded(id, req.key());
        return Result.ok();
    }

    @PostMapping("/{id}/publish")
    public Result<Void> publish(@PathVariable long id) {
        contentService.publishDrama(id);
        return Result.ok();
    }

    @PostMapping("/{id}/offline")
    public Result<Void> offline(@PathVariable long id) {
        contentService.offlineDrama(id);
        return Result.ok();
    }

    /** 删除整剧：仅超管；上线中与有人解锁过的剧会被拒（见 docs/design/P5-08）。 */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable long id) {
        deleteService.deleteDrama(id);
        return Result.ok();
    }

    @PostMapping("/{id}/episodes")
    public Result<Map<String, Long>> createEpisode(@PathVariable long id,
                                                   @Valid @RequestBody CreateEpisodeReq req) {
        return Result.ok(Map.of("id", contentService.createEpisode(id, req)));
    }
}