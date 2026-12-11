package com.yichen.drama.content.admin.api;

import com.yichen.drama.common.api.Result;
import com.yichen.drama.content.admin.service.AdminContentService;
import com.yichen.drama.content.admin.service.AdminMediaService;
import com.yichen.drama.content.admin.service.ContentDeleteService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 后台分集管理：改集、传片、单集上下架。 */
@RestController
@RequestMapping("/api/v1/admin/episodes")
public class AdminEpisodeController {

    private final AdminContentService contentService;
    private final AdminMediaService mediaService;
    private final ContentDeleteService deleteService;

    public AdminEpisodeController(AdminContentService contentService, AdminMediaService mediaService,
                                  ContentDeleteService deleteService) {
        this.contentService = contentService;
        this.mediaService = mediaService;
        this.deleteService = deleteService;
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable long id, @Valid @RequestBody UpdateEpisodeReq req) {
        contentService.updateEpisode(id, req);
        return Result.ok();
    }

    @PostMapping("/{id}/upload-ticket")
    public Result<UploadTicketResp> uploadTicket(@PathVariable long id,
                                                 @Valid @RequestBody UploadTicketReq req) {
        return Result.ok(mediaService.sourceTicket(id, req.contentType(), req.ext()));
    }

    @PostMapping("/{id}/uploaded")
    public Result<Map<String, Long>> uploaded(@PathVariable long id, @Valid @RequestBody UploadedReq req) {
        return Result.ok(Map.of("taskId", mediaService.sourceUploaded(id, req.key())));
    }

    @PostMapping("/{id}/offline")
    public Result<Void> offline(@PathVariable long id) {
        contentService.offlineEpisode(id);
        return Result.ok();
    }

    /** 删除单集：仅超管；上线剧的集与有人解锁过的集会被拒。 */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable long id) {
        deleteService.deleteEpisode(id);
        return Result.ok();
    }

    @PostMapping("/{id}/online")
    public Result<Void> online(@PathVariable long id) {
        contentService.onlineEpisode(id);
        return Result.ok();
    }
}