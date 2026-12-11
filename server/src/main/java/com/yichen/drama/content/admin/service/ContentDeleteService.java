package com.yichen.drama.content.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.yichen.drama.admin.domain.AdminRole;
import com.yichen.drama.admin.service.AdminAuditService;
import com.yichen.drama.common.auth.AdminContext;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.domain.ContentStatus;
import com.yichen.drama.content.entity.DramaEntity;
import com.yichen.drama.content.entity.EpisodeEntity;
import com.yichen.drama.content.mapper.DramaMapper;
import com.yichen.drama.content.mapper.EpisodeMapper;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.media.entity.TranscodeTaskEntity;
import com.yichen.drama.media.mapper.TranscodeTaskMapper;
import com.yichen.drama.media.playback.entity.PlayRecordEntity;
import com.yichen.drama.media.playback.mapper.PlayRecordMapper;
import com.yichen.drama.user.favorite.entity.FavoriteEntity;
import com.yichen.drama.user.favorite.mapper.FavoriteMapper;
import com.yichen.drama.wallet.entity.UnlockRecordEntity;
import com.yichen.drama.wallet.mapper.UnlockRecordMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 剧与集的删除：先做保护校验，再级联清理。
 * 核心约束：上线中不许删、有人付过金币解锁不许删——后者是用户资产，删了钱就白花。
 */
@Service
public class ContentDeleteService {

    private static final Logger log = LoggerFactory.getLogger(ContentDeleteService.class);

    private final DramaMapper dramaMapper;
    private final EpisodeMapper episodeMapper;
    private final TranscodeTaskMapper transcodeTaskMapper;
    private final PlayRecordMapper playRecordMapper;
    private final FavoriteMapper favoriteMapper;
    private final UnlockRecordMapper unlockRecordMapper;
    private final ObjectStorage storage;
    private final AdminAuditService auditService;

    public ContentDeleteService(DramaMapper dramaMapper, EpisodeMapper episodeMapper,
                                TranscodeTaskMapper transcodeTaskMapper,
                                PlayRecordMapper playRecordMapper, FavoriteMapper favoriteMapper,
                                UnlockRecordMapper unlockRecordMapper, ObjectStorage storage,
                                AdminAuditService auditService) {
        this.dramaMapper = dramaMapper;
        this.episodeMapper = episodeMapper;
        this.transcodeTaskMapper = transcodeTaskMapper;
        this.playRecordMapper = playRecordMapper;
        this.favoriteMapper = favoriteMapper;
        this.unlockRecordMapper = unlockRecordMapper;
        this.storage = storage;
        this.auditService = auditService;
    }

    @Transactional
    public void deleteDrama(long dramaId) {
        requireSuperAdmin();
        DramaEntity drama = dramaMapper.selectById(dramaId);
        if (drama == null) {
            throw new BizException(ErrorCode.DRAMA_NOT_FOUND);
        }
        if (Integer.valueOf(ContentStatus.DRAMA_ONLINE).equals(drama.getStatus())) {
            throw new BizException(ErrorCode.CONTENT_STATE_INVALID);
        }
        if (unlockCount(dramaId, null) > 0) {
            throw new BizException(ErrorCode.CONTENT_DELETE_LOCKED);
        }

        long episodes = episodeMapper.delete(new LambdaQueryWrapper<EpisodeEntity>()
                .eq(EpisodeEntity::getDramaId, dramaId));
        transcodeTaskMapper.delete(new LambdaQueryWrapper<TranscodeTaskEntity>()
                .eq(TranscodeTaskEntity::getDramaId, dramaId));
        playRecordMapper.delete(new LambdaQueryWrapper<PlayRecordEntity>()
                .eq(PlayRecordEntity::getDramaId, dramaId));
        favoriteMapper.delete(new LambdaQueryWrapper<FavoriteEntity>()
                .eq(FavoriteEntity::getDramaId, dramaId));
        dramaMapper.deleteById(dramaId);

        auditService.record("drama.delete", "drama", String.valueOf(dramaId),
                "{\"title\":" + quote(drama.getTitle()) + ",\"episodes\":" + episodes
                        + ",\"status\":" + drama.getStatus() + "}");
        afterCommit(() -> deletePrefixQuietly("drama/" + dramaId + "/"));
    }

    @Transactional
    public void deleteEpisode(long episodeId) {
        requireSuperAdmin();
        EpisodeEntity episode = episodeMapper.selectById(episodeId);
        if (episode == null) {
            throw new BizException(ErrorCode.EPISODE_NOT_FOUND);
        }
        DramaEntity drama = dramaMapper.selectById(episode.getDramaId());
        if (drama != null && Integer.valueOf(ContentStatus.DRAMA_ONLINE).equals(drama.getStatus())) {
            throw new BizException(ErrorCode.CONTENT_STATE_INVALID);
        }
        if (unlockCount(episode.getDramaId(), episodeId) > 0) {
            throw new BizException(ErrorCode.CONTENT_DELETE_LOCKED);
        }

        transcodeTaskMapper.delete(new LambdaQueryWrapper<TranscodeTaskEntity>()
                .eq(TranscodeTaskEntity::getDramaId, episode.getDramaId())
                .eq(TranscodeTaskEntity::getEpisodeNo, episode.getNo()));
        playRecordMapper.delete(new LambdaQueryWrapper<PlayRecordEntity>()
                .eq(PlayRecordEntity::getEpisodeId, episodeId));
        episodeMapper.deleteById(episodeId);

        // 集数按实际回写；集号不重排，删中间集会留号洞（见 docs/design/P5-08）
        Long remaining = episodeMapper.selectCount(new LambdaQueryWrapper<EpisodeEntity>()
                .eq(EpisodeEntity::getDramaId, episode.getDramaId()));
        dramaMapper.update(null, new LambdaUpdateWrapper<DramaEntity>()
                .eq(DramaEntity::getId, episode.getDramaId())
                .set(DramaEntity::getTotalEpisodes, remaining == null ? 0 : remaining.intValue()));

        auditService.record("episode.delete", "episode", String.valueOf(episodeId),
                "{\"dramaId\":" + episode.getDramaId() + ",\"no\":" + episode.getNo() + "}");
        afterCommit(() -> deletePrefixQuietly("drama/" + episode.getDramaId() + "/ep" + episode.getNo() + "/"));
    }

    private long unlockCount(long dramaId, Long episodeId) {
        LambdaQueryWrapper<UnlockRecordEntity> query = new LambdaQueryWrapper<UnlockRecordEntity>()
                .eq(UnlockRecordEntity::getDramaId, dramaId);
        if (episodeId != null) {
            query.eq(UnlockRecordEntity::getEpisodeId, episodeId);
        }
        Long count = unlockRecordMapper.selectCount(query);
        return count == null ? 0L : count;
    }

    /** 对象清理放在事务提交之后：提交失败时不能先把文件删了 */
    private void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    /** 对象清理是 best-effort：DB 已经删了，前缀按 ID 可重算，人工能补 */
    private void deletePrefixQuietly(String prefix) {
        try {
            int deleted = storage.deletePrefix(prefix);
            log.info("content deleted, prefix={}, objects={}", prefix, deleted);
        } catch (RuntimeException e) {
            log.warn("对象前缀清理失败，需人工清理 prefix={}: {}", prefix, e.getMessage());
        }
    }

    private void requireSuperAdmin() {
        AdminContext.Principal actor = AdminContext.require();
        if (actor.role() != AdminRole.SUPER_ADMIN) {
            throw new BizException(ErrorCode.ADMIN_FORBIDDEN);
        }
    }

    private static String quote(String value) {
        if (value == null) {
            return "null";
        }
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}