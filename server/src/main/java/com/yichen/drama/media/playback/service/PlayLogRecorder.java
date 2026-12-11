package com.yichen.drama.media.playback.service;

import com.yichen.drama.content.entity.EpisodeEntity;
import com.yichen.drama.content.heat.service.HeatCounter;
import com.yichen.drama.media.playback.config.PlayLogProperties;
import com.yichen.drama.media.playback.domain.PlaySession;
import com.yichen.drama.media.playback.entity.PlayLogEntity;
import com.yichen.drama.media.playback.mapper.PlayLogMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * 播放明细写入：一行 = 一次播放会话。
 * 会话靠 Redis 记着「这次播放对应哪一行」，30 分钟内继续上报就续写，超时再开一行。
 * 独立事务：明细写失败不能把进度上报的事务拖回滚（由调用方 catch 兜住）。
 */
@Service
public class PlayLogRecorder {

    private static final Logger log = LoggerFactory.getLogger(PlayLogRecorder.class);
    private static final String KEY_SESSION = "yc:v1:play:sess:";
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final PlayLogMapper playLogMapper;
    private final StringRedisTemplate redis;
    private final PlayLogProperties props;
    private final HeatCounter heatCounter;

    public PlayLogRecorder(PlayLogMapper playLogMapper, StringRedisTemplate redis,
                           PlayLogProperties props, HeatCounter heatCounter) {
        this.playLogMapper = playLogMapper;
        this.redis = redis;
        this.props = props;
        this.heatCounter = heatCounter;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(long uid, long dramaId, EpisodeEntity episode,
                       int positionSec, int durationSec, boolean finished) {
        String key = KEY_SESSION + uid + ":" + episode.getId();
        PlaySession session = readSession(key);
        LocalDateTime now = LocalDateTime.now(ZONE).truncatedTo(ChronoUnit.MILLIS);
        int finishedFlag = finished ? 1 : 0;

        boolean continued = false;
        if (session != null) {
            int rows = playLogMapper.touch(session.playLogId(), session.startedAt(), now,
                    positionSec, durationSec, finishedFlag);
            if (rows > 0) {
                finishOrRenew(key, session, finished);
                continued = true;
            } else {
                // 行不在了（分区被清理）或分区内定位不到：当作新会话重开
                log.debug("play session row {} missing, opening a new one", session.playLogId());
                deleteQuietly(key);
            }
        }

        if (!continued) {
            PlayLogEntity row = new PlayLogEntity();
            row.setUid(uid);
            row.setDramaId(dramaId);
            row.setEpisodeId(episode.getId());
            row.setEpisodeNo(episode.getNo());
            row.setStartedAt(now);
            row.setLastAt(now);
            row.setMaxPositionSec(positionSec);
            row.setDurationSec(durationSec);
            row.setFinished(finishedFlag);
            playLogMapper.insert(row);
            // 热度按会话计：一次播放会话 +1，续写不重复加
            heatCounter.play(dramaId);
            finishOrRenew(key, new PlaySession(row.getId(), now.atZone(ZONE).toInstant().toEpochMilli()),
                    finished);
        }

        if (finished) {
            // 完播本身带幂等（同一人同集同天只算一次），两个分支都可以直接调
            heatCounter.finish(uid, dramaId, episode.getId());
        }
    }

    /** 完播就结束会话，下次再看算新的一次播放；否则续期 */
    private void finishOrRenew(String key, PlaySession session, boolean finished) {
        if (finished) {
            deleteQuietly(key);
            return;
        }
        long ttl = props.sessionTtlMinutes();
        try {
            redis.opsForValue().set(key, session.encode(), Duration.ofMinutes(ttl));
        } catch (RuntimeException e) {
            // 会话记不住会多算播放次数，但不该影响播放本身
            log.warn("play session not cached key={}: {}", key, e.getMessage());
        }
    }

    private PlaySession readSession(String key) {
        try {
            return PlaySession.parse(redis.opsForValue().get(key));
        } catch (RuntimeException e) {
            log.warn("play session read failed key={}: {}", key, e.getMessage());
            return null;
        }
    }

    private void deleteQuietly(String key) {
        try {
            redis.delete(key);
        } catch (RuntimeException e) {
            log.warn("play session delete failed key={}: {}", key, e.getMessage());
        }
    }
}