package com.yichen.drama.content.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yichen.drama.admin.service.AdminAuditService;
import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.admin.api.AdminDramaBriefResp;
import com.yichen.drama.content.admin.api.AdminDramaDetailResp;
import com.yichen.drama.content.admin.api.AdminEpisodeResp;
import com.yichen.drama.content.admin.api.CreateDramaReq;
import com.yichen.drama.content.admin.api.CreateEpisodeReq;
import com.yichen.drama.content.admin.api.UpdateDramaReq;
import com.yichen.drama.content.admin.api.UpdateEpisodeReq;
import com.yichen.drama.content.admin.domain.DramaStatusMachine;
import com.yichen.drama.content.domain.ContentStatus;
import com.yichen.drama.content.entity.DramaEntity;
import com.yichen.drama.content.entity.EpisodeEntity;
import com.yichen.drama.content.mapper.DramaMapper;
import com.yichen.drama.content.mapper.EpisodeMapper;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.media.entity.TranscodeTaskEntity;
import com.yichen.drama.media.mapper.TranscodeTaskMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 后台内容管理：建改查、上下架、单集上下架。写动作全部落审计。 */
@Service
public class AdminContentService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final Duration COVER_TTL = Duration.ofMinutes(15);

    private final DramaMapper dramaMapper;
    private final EpisodeMapper episodeMapper;
    private final ObjectStorage storage;
    private final AdminAuditService auditService;
    private final TranscodeTaskMapper transcodeTaskMapper;

    public AdminContentService(DramaMapper dramaMapper, EpisodeMapper episodeMapper,
                               ObjectStorage storage, AdminAuditService auditService,
                               TranscodeTaskMapper transcodeTaskMapper) {
        this.dramaMapper = dramaMapper;
        this.episodeMapper = episodeMapper;
        this.storage = storage;
        this.auditService = auditService;
        this.transcodeTaskMapper = transcodeTaskMapper;
    }

    public PageResult<AdminDramaBriefResp> listDramas(Integer status, String keyword, int page, int size) {
        LambdaQueryWrapper<DramaEntity> query = new LambdaQueryWrapper<>();
        if (status != null) {
            query.eq(DramaEntity::getStatus, status);
        }
        if (keyword != null && !keyword.isBlank()) {
            query.like(DramaEntity::getTitle, keyword.trim());
        }
        query.orderByDesc(DramaEntity::getId);

        Page<DramaEntity> result = dramaMapper.selectPage(Page.of(page, size), query);
        Map<Long, Integer> readyCounts = readyCounts(result.getRecords());
        List<AdminDramaBriefResp> list = result.getRecords().stream()
                .map(drama -> toBrief(drama, readyCounts.getOrDefault(drama.getId(), 0)))
                .toList();
        return PageResult.of(list, result.getTotal(), page, size);
    }

    public AdminDramaDetailResp detail(long dramaId) {
        DramaEntity drama = requireDrama(dramaId);
        List<EpisodeEntity> episodes = episodeMapper.selectList(new LambdaQueryWrapper<EpisodeEntity>()
                .eq(EpisodeEntity::getDramaId, dramaId)
                .orderByAsc(EpisodeEntity::getNo));
        List<AdminEpisodeResp> rows = episodes.stream().map(this::toEpisodeResp).toList();
        return new AdminDramaDetailResp(drama.getId(), drama.getTitle(), drama.getSlug(),
                drama.getSubtitle(), drama.getCategoryId(), drama.getCoverKey(), coverUrl(drama.getCoverKey()),
                drama.getDescription(), nz(drama.getTotalEpisodes()), nz(drama.getStatus()),
                ms(drama.getPublishedAt()), ms(drama.getUpdatedAt()), rows);
    }

    @Transactional
    public long createDrama(CreateDramaReq req) {
        DramaEntity drama = new DramaEntity();
        drama.setTitle(req.title().trim());
        drama.setSlug(newSlug());
        drama.setSubtitle(blankToNull(req.subtitle()));
        drama.setCategoryId(req.categoryId());
        drama.setDescription(blankToNull(req.description()));
        drama.setTotalEpisodes(0);
        drama.setHeat(0L);
        drama.setHotScore(0);
        drama.setStatus(ContentStatus.DRAMA_DRAFT);
        dramaMapper.insert(drama);

        auditService.record("drama.create", "drama", String.valueOf(drama.getId()),
                "{\"title\":" + quote(drama.getTitle()) + ",\"categoryId\":" + drama.getCategoryId() + "}");
        return drama.getId();
    }

    @Transactional
    public void updateDrama(long dramaId, UpdateDramaReq req) {
        DramaEntity drama = requireDrama(dramaId);
        String before = drama.getTitle();
        int updated = dramaMapper.update(null, new LambdaUpdateWrapper<DramaEntity>()
                .eq(DramaEntity::getId, dramaId)
                .set(DramaEntity::getTitle, req.title().trim())
                .set(DramaEntity::getSubtitle, blankToNull(req.subtitle()))
                .set(DramaEntity::getCategoryId, req.categoryId())
                .set(DramaEntity::getDescription, blankToNull(req.description())));
        if (updated == 0) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        auditService.record("drama.update", "drama", String.valueOf(dramaId),
                "{\"titleBefore\":" + quote(before) + ",\"titleAfter\":" + quote(req.title().trim()) + "}");
    }

    /** 上架：至少一集可播 + 至少一集免费，总集数按实际回写。 */
    @Transactional
    public void publishDrama(long dramaId) {
        DramaEntity drama = requireDrama(dramaId);
        DramaStatusMachine.requirePublish(nz(drama.getStatus()));

        int ready = countEpisodes(dramaId, ContentStatus.EPISODE_READY, null);
        if (ready == 0) {
            throw new BizException(ErrorCode.NO_PLAYABLE_EPISODE);
        }
        if (countEpisodes(dramaId, ContentStatus.EPISODE_READY, Boolean.TRUE) == 0) {
            throw new BizException(ErrorCode.NO_FREE_EPISODE);
        }
        int total = countEpisodes(dramaId, null, null);

        int updated = dramaMapper.update(null, new LambdaUpdateWrapper<DramaEntity>()
                .eq(DramaEntity::getId, dramaId)
                .eq(DramaEntity::getStatus, drama.getStatus())
                .set(DramaEntity::getStatus, ContentStatus.DRAMA_ONLINE)
                .set(DramaEntity::getTotalEpisodes, total)
                .setSql("published_at = IFNULL(published_at, NOW(3))"));
        if (updated == 0) {
            throw new BizException(ErrorCode.CONTENT_STATE_INVALID);
        }
        auditService.record("drama.publish", "drama", String.valueOf(dramaId),
                "{\"from\":" + drama.getStatus() + ",\"to\":" + ContentStatus.DRAMA_ONLINE
                        + ",\"episodes\":" + total + "}");
    }

    @Transactional
    public void offlineDrama(long dramaId) {
        DramaEntity drama = requireDrama(dramaId);
        DramaStatusMachine.requireOffline(nz(drama.getStatus()));
        int updated = dramaMapper.update(null, new LambdaUpdateWrapper<DramaEntity>()
                .eq(DramaEntity::getId, dramaId)
                .eq(DramaEntity::getStatus, ContentStatus.DRAMA_ONLINE)
                .set(DramaEntity::getStatus, ContentStatus.DRAMA_OFFLINE));
        if (updated == 0) {
            throw new BizException(ErrorCode.CONTENT_STATE_INVALID);
        }
        auditService.record("drama.offline", "drama", String.valueOf(dramaId),
                "{\"from\":" + ContentStatus.DRAMA_ONLINE + ",\"to\":" + ContentStatus.DRAMA_OFFLINE + "}");
    }

    @Transactional
    public long createEpisode(long dramaId, CreateEpisodeReq req) {
        requireDrama(dramaId);
        long exists = episodeMapper.selectCount(new LambdaQueryWrapper<EpisodeEntity>()
                .eq(EpisodeEntity::getDramaId, dramaId)
                .eq(EpisodeEntity::getNo, req.no()));
        if (exists > 0) {
            throw new BizException(ErrorCode.EPISODE_NO_DUPLICATE);
        }
        long price = normalizePrice(req.free(), req.coinPrice(), 0L);

        EpisodeEntity episode = new EpisodeEntity();
        episode.setDramaId(dramaId);
        episode.setNo(req.no());
        episode.setTitle(blankToNull(req.title()));
        episode.setDurationSec(0);
        episode.setFree(req.free() ? 1 : 0);
        episode.setCoinPrice(price);
        episode.setStatus(ContentStatus.EPISODE_PENDING);
        episodeMapper.insert(episode);

        syncTotalEpisodes(dramaId);
        auditService.record("episode.create", "episode", String.valueOf(episode.getId()),
                "{\"dramaId\":" + dramaId + ",\"no\":" + req.no() + ",\"free\":" + req.free()
                        + ",\"coinPrice\":" + price + "}");
        return episode.getId();
    }

    @Transactional
    public void updateEpisode(long episodeId, UpdateEpisodeReq req) {
        EpisodeEntity episode = requireEpisode(episodeId);
        String title = req.title() == null ? episode.getTitle() : blankToNull(req.title());
        boolean free = req.free() == null ? isFree(episode) : req.free();
        long price = normalizePrice(free, req.coinPrice(), nz(episode.getCoinPrice()));

        episodeMapper.update(null, new LambdaUpdateWrapper<EpisodeEntity>()
                .eq(EpisodeEntity::getId, episodeId)
                .set(EpisodeEntity::getTitle, title)
                .set(EpisodeEntity::getFree, free ? 1 : 0)
                .set(EpisodeEntity::getCoinPrice, price));
        auditService.record("episode.update", "episode", String.valueOf(episodeId),
                "{\"no\":" + episode.getNo() + ",\"free\":" + free + ",\"coinPrice\":" + price + "}");
    }

    @Transactional
    public void offlineEpisode(long episodeId) {
        EpisodeEntity episode = requireEpisode(episodeId);
        DramaStatusMachine.requireEpisodeOffline(nz(episode.getStatus()));
        int updated = episodeMapper.update(null, new LambdaUpdateWrapper<EpisodeEntity>()
                .eq(EpisodeEntity::getId, episodeId)
                .eq(EpisodeEntity::getStatus, ContentStatus.EPISODE_READY)
                .set(EpisodeEntity::getStatus, ContentStatus.EPISODE_OFFLINE));
        if (updated == 0) {
            throw new BizException(ErrorCode.CONTENT_STATE_INVALID);
        }
        auditService.record("episode.offline", "episode", String.valueOf(episodeId),
                "{\"dramaId\":" + episode.getDramaId() + ",\"no\":" + episode.getNo()
                        + ",\"from\":" + ContentStatus.EPISODE_READY + ",\"to\":" + ContentStatus.EPISODE_OFFLINE + "}");
    }

    @Transactional
    public void onlineEpisode(long episodeId) {
        EpisodeEntity episode = requireEpisode(episodeId);
        DramaStatusMachine.requireEpisodeOnline(nz(episode.getStatus()));
        int updated = episodeMapper.update(null, new LambdaUpdateWrapper<EpisodeEntity>()
                .eq(EpisodeEntity::getId, episodeId)
                .eq(EpisodeEntity::getStatus, ContentStatus.EPISODE_OFFLINE)
                .set(EpisodeEntity::getStatus, ContentStatus.EPISODE_READY));
        if (updated == 0) {
            throw new BizException(ErrorCode.CONTENT_STATE_INVALID);
        }
        auditService.record("episode.online", "episode", String.valueOf(episodeId),
                "{\"dramaId\":" + episode.getDramaId() + ",\"no\":" + episode.getNo()
                        + ",\"from\":" + ContentStatus.EPISODE_OFFLINE + ",\"to\":" + ContentStatus.EPISODE_READY + "}");
    }

    public DramaEntity requireDrama(long dramaId) {
        DramaEntity drama = dramaMapper.selectById(dramaId);
        if (drama == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "剧集不存在");
        }
        return drama;
    }

    public EpisodeEntity requireEpisode(long episodeId) {
        EpisodeEntity episode = episodeMapper.selectById(episodeId);
        if (episode == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "分集不存在");
        }
        return episode;
    }

    private void syncTotalEpisodes(long dramaId) {
        int total = countEpisodes(dramaId, null, null);
        dramaMapper.update(null, new LambdaUpdateWrapper<DramaEntity>()
                .eq(DramaEntity::getId, dramaId)
                .set(DramaEntity::getTotalEpisodes, total));
    }

    private int countEpisodes(long dramaId, Integer status, Boolean free) {
        LambdaQueryWrapper<EpisodeEntity> query = new LambdaQueryWrapper<EpisodeEntity>()
                .eq(EpisodeEntity::getDramaId, dramaId);
        if (status != null) {
            query.eq(EpisodeEntity::getStatus, status);
        }
        if (free != null) {
            query.eq(EpisodeEntity::getFree, free ? 1 : 0);
        }
        return Math.toIntExact(episodeMapper.selectCount(query));
    }

    private long normalizePrice(boolean free, Long price, long fallback) {
        if (free) {
            return 0L;
        }
        long value = price == null ? fallback : price;
        if (value < 1) {
            throw new BizException(ErrorCode.PARAM_INVALID, "付费集必须设置解锁金币");
        }
        return value;
    }

    private AdminDramaBriefResp toBrief(DramaEntity drama, int readyEpisodes) {
        return new AdminDramaBriefResp(drama.getId(), drama.getTitle(), drama.getSlug(),
                coverUrl(drama.getCoverKey()), drama.getCategoryId(),
                nz(drama.getTotalEpisodes()), readyEpisodes, nz(drama.getStatus()),
                ms(drama.getPublishedAt()), ms(drama.getUpdatedAt()));
    }

    private AdminEpisodeResp toEpisodeResp(EpisodeEntity episode) {
        int status = nz(episode.getStatus());
        return new AdminEpisodeResp(episode.getId(), nz(episode.getNo()), episode.getTitle(),
                nz(episode.getDurationSec()), isFree(episode), nz(episode.getCoinPrice()),
                episode.getSourceKey() != null && !episode.getSourceKey().isBlank(),
                status, status == ContentStatus.EPISODE_FAILED ? lastTranscodeError(episode) : null,
                ms(episode.getUpdatedAt()));
    }

    /** 列表一次聚合可播集数；空列表直接返回，避免拼出 IN () 的非法 SQL。 */
    private Map<Long, Integer> readyCounts(List<DramaEntity> dramas) {
        if (dramas.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = dramas.stream().map(DramaEntity::getId).toList();
        Map<Long, Integer> counts = new HashMap<>();
        for (Map<String, Object> row : episodeMapper.countReadyByDramaIds(ids)) {
            Object dramaId = row.get("dramaId");
            Object ready = row.get("readyCount");
            if (dramaId instanceof Number id && ready instanceof Number value) {
                counts.put(id.longValue(), value.intValue());
            }
        }
        return counts;
    }

    /** 转码失败原因：取该集最近一条任务，给运营一个可读的排查线索。 */
    private String lastTranscodeError(EpisodeEntity episode) {
        TranscodeTaskEntity task = transcodeTaskMapper.selectOne(new LambdaQueryWrapper<TranscodeTaskEntity>()
                .eq(TranscodeTaskEntity::getDramaId, episode.getDramaId())
                .eq(TranscodeTaskEntity::getEpisodeNo, episode.getNo())
                .orderByDesc(TranscodeTaskEntity::getId)
                .last("LIMIT 1"));
        return task == null ? null : task.getErrorMsg();
    }

    private String coverUrl(String key) {
        return key == null || key.isBlank() ? null : storage.presignGet(key, COVER_TTL);
    }

    private boolean isFree(EpisodeEntity episode) {
        return episode.getFree() != null && episode.getFree() == 1;
    }

    private String newSlug() {
        return "d" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String quote(String value) {
        return value == null ? "null" : "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static int nz(Integer value) {
        return value == null ? 0 : value;
    }

    private static long nz(Long value) {
        return value == null ? 0L : value;
    }

    private static Long ms(LocalDateTime time) {
        return time == null ? null : time.atZone(ZONE).toInstant().toEpochMilli();
    }
}