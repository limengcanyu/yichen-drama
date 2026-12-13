package com.yichen.drama.media.playback.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.api.PageParams;
import com.yichen.drama.content.domain.UnlockPolicy;
import com.yichen.drama.content.entity.DramaEntity;
import com.yichen.drama.content.entity.EpisodeEntity;
import com.yichen.drama.content.mapper.DramaMapper;
import com.yichen.drama.content.mapper.EpisodeMapper;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.media.playback.api.DramaProgressResp;
import com.yichen.drama.media.playback.api.HistoryItemResp;
import com.yichen.drama.media.playback.domain.ProgressRules;
import com.yichen.drama.media.playback.entity.PlayRecordEntity;
import com.yichen.drama.media.playback.mapper.PlayRecordMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 播放进度：上报合并、续播点、观看历史。 */
@Service
public class PlaybackService {

    private static final Logger log = LoggerFactory.getLogger(PlaybackService.class);
    private static final Duration COVER_TTL = Duration.ofMinutes(15);

    private final PlayRecordMapper recordMapper;
    private final DramaMapper dramaMapper;
    private final EpisodeMapper episodeMapper;
    private final UnlockPolicy unlockPolicy;
    private final ObjectStorage storage;
    private final PlayLogRecorder playLogRecorder;

    public PlaybackService(PlayRecordMapper recordMapper, DramaMapper dramaMapper,
                           EpisodeMapper episodeMapper, UnlockPolicy unlockPolicy,
                           ObjectStorage storage, PlayLogRecorder playLogRecorder) {
        this.recordMapper = recordMapper;
        this.dramaMapper = dramaMapper;
        this.episodeMapper = episodeMapper;
        this.unlockPolicy = unlockPolicy;
        this.storage = storage;
        this.playLogRecorder = playLogRecorder;
    }

    /** 上报进度。校验链条与播放信息一致，额外要求「已解锁」——否则能伪造付费集进度。 */
    public ProgressRules.Merged report(long uid, long dramaId, int episodeNo,
                                       int positionSec, int durationSec) {
        DramaEntity drama = dramaMapper.selectById(dramaId);
        if (drama == null || !Integer.valueOf(1).equals(drama.getStatus())) {
            throw new BizException(ErrorCode.DRAMA_NOT_FOUND);
        }
        EpisodeEntity episode = findEpisode(dramaId, episodeNo);
        if (episode == null) {
            throw new BizException(ErrorCode.EPISODE_NOT_FOUND);
        }
        if (Integer.valueOf(3).equals(episode.getStatus())) {
            throw new BizException(ErrorCode.EPISODE_OFFLINE);
        }
        if (!Integer.valueOf(1).equals(episode.getStatus())) {
            throw new BizException(ErrorCode.TRANSCODING);
        }
        if (!unlockPolicy.isUnlocked(uid, episode)) {
            throw new BizException(ErrorCode.EPISODE_LOCKED);
        }

        PlayRecordEntity existing = findByUidAndEpisode(uid, episode.getId());
        int oldPosition = existing == null ? 0 : nz(existing.getPositionSec());
        boolean oldFinished = existing != null && Integer.valueOf(1).equals(existing.getFinished());

        ProgressRules.Merged merged =
                ProgressRules.merge(oldPosition, oldFinished, positionSec, durationSec);

        int duration = durationSec > 0 ? durationSec : (existing == null ? 0 : nz(existing.getDurationSec()));
        if (existing == null) {
            PlayRecordEntity created = new PlayRecordEntity();
            created.setUid(uid);
            created.setDramaId(dramaId);
            created.setEpisodeId(episode.getId());
            created.setEpisodeNo(episodeNo);
            created.setPositionSec(merged.positionSec());
            created.setDurationSec(duration);
            created.setFinished(merged.finished() ? 1 : 0);
            created.setCreatedAt(LocalDateTime.now());
            created.setUpdatedAt(LocalDateTime.now());
            recordMapper.insert(created);
        } else {
            // 位置没前进也要刷新「最近观看」，否则历史排序会停在上一次
            existing.setPositionSec(merged.positionSec());
            existing.setDurationSec(duration);
            existing.setFinished(merged.finished() ? 1 : 0);
            existing.setUpdatedAt(LocalDateTime.now());
            recordMapper.updateById(existing);
        }

        // 明细是分析数据：写失败只记日志，不影响用户的进度上报
        try {
            // 明细记「这一场」的真实位置与是否看完，不用合并后的 sticky 值
            playLogRecorder.record(uid, dramaId, episode, positionSec, duration,
                    ProgressRules.isFinished(positionSec, duration));
        } catch (RuntimeException e) {
            log.warn("play log write failed uid={} episode={}: {}", uid, episode.getId(), e.getMessage());
        }
        return merged;
    }

    /** 续播点；未登录或没看过返回 0。 */
    public int resumeAt(Long uid, long dramaId, int episodeNo) {
        if (uid == null) {
            return 0;
        }
        EpisodeEntity episode = findEpisode(dramaId, episodeNo);
        if (episode == null) {
            return 0;
        }
        PlayRecordEntity record = findByUidAndEpisode(uid, episode.getId());
        if (record == null) {
            return 0;
        }
        return ProgressRules.resumeAt(nz(record.getPositionSec()), nz(record.getDurationSec()),
                Integer.valueOf(1).equals(record.getFinished()));
    }

    /**
     * 某部剧最近一次观看：详情页选集用它标「上次看到第 N 集」。
     * 没有记录返回 empty，控制器给 data:null——不是错误。
     */
    public Optional<DramaProgressResp> latest(long uid, long dramaId) {
        PlayRecordEntity record = recordMapper.selectOne(new LambdaQueryWrapper<PlayRecordEntity>()
                .eq(PlayRecordEntity::getUid, uid)
                .eq(PlayRecordEntity::getDramaId, dramaId)
                .orderByDesc(PlayRecordEntity::getUpdatedAt)
                .orderByDesc(PlayRecordEntity::getId)
                .last("limit 1"));
        if (record == null) {
            return Optional.empty();
        }
        int position = nz(record.getPositionSec());
        int duration = nz(record.getDurationSec());
        int percent = duration > 0 ? Math.min(100, (int) Math.round(position * 100.0 / duration)) : 0;
        return Optional.of(new DramaProgressResp(
                dramaId,
                nz(record.getEpisodeNo()),
                position,
                percent,
                Integer.valueOf(1).equals(record.getFinished())));
    }

    public PageResult<HistoryItemResp> history(long uid, PageParams params) {
        long total = recordMapper.selectCount(new LambdaQueryWrapper<PlayRecordEntity>()
                .eq(PlayRecordEntity::getUid, uid));

        List<PlayRecordEntity> records = recordMapper.selectList(
                new LambdaQueryWrapper<PlayRecordEntity>()
                        .eq(PlayRecordEntity::getUid, uid)
                        .orderByDesc(PlayRecordEntity::getUpdatedAt)
                        .orderByDesc(PlayRecordEntity::getId)
                        .last("limit " + params.size() + " offset " + (long) (params.page() - 1) * params.size()));

        Map<Long, DramaEntity> dramas = loadDramas(records);
        List<HistoryItemResp> list = records.stream()
                .map(r -> toItem(r, dramas.get(r.getDramaId())))
                .toList();
        return PageResult.of(list, total, params.page(), params.size());
    }

    private Map<Long, DramaEntity> loadDramas(List<PlayRecordEntity> records) {
        List<Long> ids = records.stream().map(PlayRecordEntity::getDramaId).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return dramaMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(DramaEntity::getId, Function.identity()));
    }

    private HistoryItemResp toItem(PlayRecordEntity record, DramaEntity drama) {
        int position = nz(record.getPositionSec());
        int duration = nz(record.getDurationSec());
        int percent = duration > 0 ? Math.min(100, (int) Math.round(position * 100.0 / duration)) : 0;
        return new HistoryItemResp(
                record.getDramaId(),
                drama == null ? "已下线" : drama.getTitle(),
                drama == null ? null : coverUrl(drama.getCoverKey()),
                record.getEpisodeNo(),
                position,
                duration,
                percent,
                Integer.valueOf(1).equals(record.getFinished()),
                record.getUpdatedAt() == null ? 0L
                        : record.getUpdatedAt().atZone(java.time.ZoneId.systemDefault())
                        .toInstant().toEpochMilli());
    }

    private String coverUrl(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        try {
            return storage.presignGet(key, COVER_TTL);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private EpisodeEntity findEpisode(long dramaId, int episodeNo) {
        return episodeMapper.selectOne(new LambdaQueryWrapper<EpisodeEntity>()
                .eq(EpisodeEntity::getDramaId, dramaId)
                .eq(EpisodeEntity::getNo, episodeNo)
                .last("limit 1"));
    }

    private PlayRecordEntity findByUidAndEpisode(long uid, long episodeId) {
        return recordMapper.selectOne(new LambdaQueryWrapper<PlayRecordEntity>()
                .eq(PlayRecordEntity::getUid, uid)
                .eq(PlayRecordEntity::getEpisodeId, episodeId)
                .last("limit 1"));
    }

    private static int nz(Integer value) {
        return value == null ? 0 : value;
    }
}