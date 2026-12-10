package com.yichen.drama.media.play.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.domain.ContentStatus;
import com.yichen.drama.content.domain.UnlockPolicy;
import com.yichen.drama.content.entity.DramaEntity;
import com.yichen.drama.content.entity.EpisodeEntity;
import com.yichen.drama.content.mapper.DramaMapper;
import com.yichen.drama.content.mapper.EpisodeMapper;
import org.springframework.stereotype.Service;

/**
 * 判断「这部剧这一集，对当前请求能否放行」，以及放行时要带上什么信息。
 * 控制器只负责发 token、拼地址，业务判定都在这里，便于单测。
 */
@Service
public class PlayAccessService {

    private final DramaMapper dramaMapper;
    private final EpisodeMapper episodeMapper;
    private final UnlockPolicy unlockPolicy;

    public PlayAccessService(DramaMapper dramaMapper, EpisodeMapper episodeMapper,
                             UnlockPolicy unlockPolicy) {
        this.dramaMapper = dramaMapper;
        this.episodeMapper = episodeMapper;
        this.unlockPolicy = unlockPolicy;
    }

    /**
     * 校验通过返回可播上下文；付费且未解锁时 {@code locked=true}，不抛异常
     * （锁定是商品的正常状态，不是错误，见 P2-03 设计稿）。
     */
    public PlayAccess check(long dramaId, int episodeNo, Long uid) {
        DramaEntity drama = dramaMapper.selectById(dramaId);
        // 草稿、下架与不存在对外同码，避免借此探测未发布内容
        if (drama == null || !Integer.valueOf(ContentStatus.DRAMA_ONLINE).equals(drama.getStatus())) {
            throw new BizException(ErrorCode.DRAMA_NOT_FOUND);
        }

        EpisodeEntity episode = episodeMapper.selectOne(new LambdaQueryWrapper<EpisodeEntity>()
                .eq(EpisodeEntity::getDramaId, dramaId)
                .eq(EpisodeEntity::getNo, episodeNo)
                .last("limit 1"));
        if (episode == null) {
            throw new BizException(ErrorCode.EPISODE_NOT_FOUND);
        }

        Integer status = episode.getStatus();
        if (Integer.valueOf(ContentStatus.EPISODE_OFFLINE).equals(status)) {
            throw new BizException(ErrorCode.EPISODE_OFFLINE);
        }
        if (!Integer.valueOf(ContentStatus.EPISODE_READY).equals(status)) {
            throw new BizException(ErrorCode.TRANSCODING);
        }

        boolean unlocked = unlockPolicy.isUnlocked(uid, episode);
        long coinPrice = episode.getCoinPrice() == null ? 0L : episode.getCoinPrice();
        return new PlayAccess(episode, unlocked, unlocked ? 0L : coinPrice);
    }

    /** locked 为 true 时 coinPrice 才有效，其余字段给前端渲染解锁按钮用。 */
    public record PlayAccess(EpisodeEntity episode, boolean unlocked, long coinPrice) {

        public boolean locked() {
            return !unlocked;
        }
    }
}