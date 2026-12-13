package com.yichen.drama.tracking.api;

import com.yichen.drama.common.api.Result;
import com.yichen.drama.common.ratelimit.RateLimit;
import com.yichen.drama.tracking.service.EventService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 前端埋点上报。登录可选：未登录也收，uid 落 0，用于看匿名流量；
 * 漏斗只算登录用户。限流单独一档：一次播放最多几条事件，180 给弱网重试留余量。
 */
@RestController
@RequestMapping("/api/v1")
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    @RateLimit(permits = 180, windowSeconds = 60, name = "event")
    @PostMapping("/events")
    public Result<EventResp> report(@Valid @RequestBody EventReq req) {
        eventService.record(req);
        return Result.ok(new EventResp(true));
    }
}