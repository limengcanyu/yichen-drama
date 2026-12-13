package com.yichen.drama.media.playback.api;

import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.api.Result;
import com.yichen.drama.common.auth.RequireLogin;
import com.yichen.drama.common.auth.UserContext;
import com.yichen.drama.content.api.PageParams;
import com.yichen.drama.media.playback.domain.ProgressRules;
import com.yichen.drama.media.playback.service.PlaybackService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 播放进度与观看历史，全部需要登录。 */
@RestController
@RequestMapping("/api/v1")
public class PlaybackController {

    private final PlaybackService playbackService;

    public PlaybackController(PlaybackService playbackService) {
        this.playbackService = playbackService;
    }

    @RequireLogin
    @PostMapping("/playback/progress")
    public Result<ProgressResp> report(@Valid @RequestBody ProgressReq req) {
        ProgressRules.Merged merged = playbackService.report(
                UserContext.requireUid(), req.dramaId(), req.episodeNo(),
                req.positionSec(), req.durationOrZero());
        return Result.ok(new ProgressResp(merged.positionSec(), merged.finished()));
    }

    @RequireLogin
    @GetMapping("/user/history")
    public Result<PageResult<HistoryItemResp>> history(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return Result.ok(playbackService.history(UserContext.requireUid(),
                PageParams.of(page, size, null)));
    }

    /** 详情页选集标记：这部剧最近看到哪一集。没看过就是 data:null，不是错误。 */
    @RequireLogin
    @GetMapping("/user/progress/{dramaId}")
    public Result<DramaProgressResp> progress(@PathVariable long dramaId) {
        return Result.ok(playbackService.latest(UserContext.requireUid(), dramaId).orElse(null));
    }
}
