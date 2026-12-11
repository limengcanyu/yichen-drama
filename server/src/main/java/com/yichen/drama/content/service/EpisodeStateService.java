package com.yichen.drama.content.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.yichen.drama.content.domain.ContentStatus;
import com.yichen.drama.content.entity.EpisodeEntity;
import com.yichen.drama.content.mapper.EpisodeMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 转码结果回写分集状态。转码 Worker 调用，与后台人工操作分开，
 * 避免 Worker 依赖后台服务。两条写都带状态条件，不覆盖运营的手动操作。
 */
@Service
public class EpisodeStateService {

    private final EpisodeMapper episodeMapper;

    public EpisodeStateService(EpisodeMapper episodeMapper) {
        this.episodeMapper = episodeMapper;
    }

    /** 转码成功：待转码/转码失败 → 可播，顺手回填时长；已下架的集不动。 */
    @Transactional
    public void markReady(long dramaId, int episodeNo, int durationSec) {
        LambdaUpdateWrapper<EpisodeEntity> update = new LambdaUpdateWrapper<EpisodeEntity>()
                .eq(EpisodeEntity::getDramaId, dramaId)
                .eq(EpisodeEntity::getNo, episodeNo)
                .in(EpisodeEntity::getStatus, ContentStatus.EPISODE_PENDING, ContentStatus.EPISODE_FAILED)
                .set(EpisodeEntity::getStatus, ContentStatus.EPISODE_READY);
        if (durationSec > 0) {
            update.set(EpisodeEntity::getDurationSec, durationSec);
        }
        episodeMapper.update(null, update);
    }

    /** 重试用尽：仅当仍是待转码时置为失败，避免覆盖已下架或已可播。 */
    @Transactional
    public void markFailed(long dramaId, int episodeNo) {
        episodeMapper.update(null, new LambdaUpdateWrapper<EpisodeEntity>()
                .eq(EpisodeEntity::getDramaId, dramaId)
                .eq(EpisodeEntity::getNo, episodeNo)
                .eq(EpisodeEntity::getStatus, ContentStatus.EPISODE_PENDING)
                .set(EpisodeEntity::getStatus, ContentStatus.EPISODE_FAILED));
    }
}