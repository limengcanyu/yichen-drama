package com.yichen.drama.content.domain;

import com.yichen.drama.content.entity.EpisodeEntity;

/**
 * 这一集对这个人是否可播。匿名请求 uid 为 null。
 * 当前实现只有「免费集放行」，P4 换成查解锁记录，见 ADR-0003。
 */
public interface UnlockPolicy {

    boolean isUnlocked(Long uid, EpisodeEntity episode);
}
