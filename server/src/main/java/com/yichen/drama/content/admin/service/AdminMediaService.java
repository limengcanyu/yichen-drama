package com.yichen.drama.content.admin.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.yichen.drama.admin.service.AdminAuditService;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.admin.api.UploadTicketResp;
import com.yichen.drama.content.domain.ContentStatus;
import com.yichen.drama.content.entity.DramaEntity;
import com.yichen.drama.content.entity.EpisodeEntity;
import com.yichen.drama.content.mapper.DramaMapper;
import com.yichen.drama.content.mapper.EpisodeMapper;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.infra.storage.StorageKey;
import com.yichen.drama.media.service.TranscodeTaskService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;

/** 封面与源片的预签名上传，以及确认上传后建转码任务。 */
@Service
public class AdminMediaService {

    private static final Duration TICKET_TTL = Duration.ofMinutes(15);

    private final AdminContentService contentService;
    private final DramaMapper dramaMapper;
    private final EpisodeMapper episodeMapper;
    private final ObjectStorage storage;
    private final TranscodeTaskService transcodeTaskService;
    private final AdminAuditService auditService;

    public AdminMediaService(AdminContentService contentService, DramaMapper dramaMapper,
                             EpisodeMapper episodeMapper, ObjectStorage storage,
                             TranscodeTaskService transcodeTaskService, AdminAuditService auditService) {
        this.contentService = contentService;
        this.dramaMapper = dramaMapper;
        this.episodeMapper = episodeMapper;
        this.storage = storage;
        this.transcodeTaskService = transcodeTaskService;
        this.auditService = auditService;
    }

    public UploadTicketResp coverTicket(long dramaId, String contentType, String ext) {
        contentService.requireDrama(dramaId);
        String key = StorageKey.cover(dramaId, ext);
        return new UploadTicketResp(key, storage.presignPut(key, contentType, TICKET_TTL),
                (int) TICKET_TTL.toSeconds());
    }

    /** 确认封面已上传，回写 cover_key；老的封面 key 保留在对象存储里，便于回滚。 */
    @Transactional
    public void coverUploaded(long dramaId, String key) {
        DramaEntity drama = contentService.requireDrama(dramaId);
        requirePrefix(key, "drama/" + dramaId + "/cover/");
        requireObject(key);

        dramaMapper.update(null, new LambdaUpdateWrapper<DramaEntity>()
                .eq(DramaEntity::getId, dramaId)
                .set(DramaEntity::getCoverKey, key));
        auditService.record("drama.cover", "drama", String.valueOf(dramaId),
                "{\"title\":" + safe(drama.getTitle()) + ",\"key\":\"" + key + "\"}");
    }

    public UploadTicketResp sourceTicket(long episodeId, String contentType, String ext) {
        EpisodeEntity episode = contentService.requireEpisode(episodeId);
        String key = StorageKey.source(episode.getDramaId(), episode.getNo(), ext);
        return new UploadTicketResp(key, storage.presignPut(key, contentType, TICKET_TTL),
                (int) TICKET_TTL.toSeconds());
    }

    /**
     * 确认源片已上传：写 source_key、集回到待转码、建转码任务。
     * 已可播或已下架的集允许重新上传，状态回到 0，等 Worker 重新出片。
     */
    @Transactional
    public long sourceUploaded(long episodeId, String key) {
        EpisodeEntity episode = contentService.requireEpisode(episodeId);
        String prefix = "drama/" + episode.getDramaId() + "/ep" + episode.getNo() + "/src/";
        requirePrefix(key, prefix);
        requireObject(key);

        episodeMapper.update(null, new LambdaUpdateWrapper<EpisodeEntity>()
                .eq(EpisodeEntity::getId, episodeId)
                .set(EpisodeEntity::getSourceKey, key)
                .set(EpisodeEntity::getStatus, ContentStatus.EPISODE_PENDING));

        long taskId = transcodeTaskService.createTask(episode.getDramaId(), episode.getNo(), key);
        auditService.record("episode.upload", "episode", String.valueOf(episodeId),
                "{\"dramaId\":" + episode.getDramaId() + ",\"no\":" + episode.getNo()
                        + ",\"key\":\"" + key + "\",\"taskId\":" + taskId + "}");
        return taskId;
    }

    private void requirePrefix(String key, String prefix) {
        if (key == null || !key.startsWith(prefix)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "对象 key 与目标不匹配");
        }
    }

    private void requireObject(String key) {
        if (!storage.exists(key)) {
            throw new BizException(ErrorCode.SOURCE_NOT_UPLOADED);
        }
    }

    private static String safe(String value) {
        return value == null ? "null"
                : "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}