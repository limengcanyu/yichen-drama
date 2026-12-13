package com.yichen.drama.tracking.service;

import com.yichen.drama.common.auth.UserContext;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.tracking.api.EventReq;
import com.yichen.drama.tracking.entity.AppEventEntity;
import com.yichen.drama.tracking.mapper.AppEventMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 埋点入库。白名单是硬边界：前端传什么就存什么，等于给外部开了一张任意写表。
 * 未登录允许上报，uid 落 0，漏斗统计时再排除。
 */
@Service
public class EventService {

    /** 四个事件各有明确用途，新增一个必须同时改后台漏斗口径，不能随手加。 */
    public static final Set<String> ALLOWED = Set.of(
            "detail_view", "paywall_show", "unlock_click", "recharge_click");

    private static final int NAME_MAX = 32;
    private static final int PAGE_MAX = 32;

    private final AppEventMapper eventMapper;

    public EventService(AppEventMapper eventMapper) {
        this.eventMapper = eventMapper;
    }

    public void record(EventReq req) {
        String name = trim(req.name(), NAME_MAX);
        if (name == null || !ALLOWED.contains(name)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "未知事件名");
        }

        Long uid = UserContext.uid();
        String page = trim(req.page(), PAGE_MAX);
        AppEventEntity event = new AppEventEntity();
        event.setUid(uid == null ? 0L : uid);
        event.setName(name);
        event.setDramaId(req.dramaId() == null ? 0L : req.dramaId());
        event.setEpisodeNo(req.episodeNo() == null ? 0 : req.episodeNo());
        event.setPage(page == null ? "" : page);
        event.setCreatedAt(LocalDateTime.now());
        eventMapper.insert(event);
    }

    private static String trim(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }
}