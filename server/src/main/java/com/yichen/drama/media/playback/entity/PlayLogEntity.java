package com.yichen.drama.media.playback.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 播放明细：一行 = 一次播放会话（同一用户同一集 30 分钟内连续上报算一次）。
 * 表按月分区，主键是 (id, started_at)，所以更新必须同时带 started_at。
 */
@TableName("play_log")
public class PlayLogEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long uid;
    private Long dramaId;
    private Long episodeId;
    private Integer episodeNo;
    private LocalDateTime startedAt;
    private LocalDateTime lastAt;
    private Integer maxPositionSec;
    private Integer durationSec;
    private Integer finished;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUid() {
        return uid;
    }

    public void setUid(Long uid) {
        this.uid = uid;
    }

    public Long getDramaId() {
        return dramaId;
    }

    public void setDramaId(Long dramaId) {
        this.dramaId = dramaId;
    }

    public Long getEpisodeId() {
        return episodeId;
    }

    public void setEpisodeId(Long episodeId) {
        this.episodeId = episodeId;
    }

    public Integer getEpisodeNo() {
        return episodeNo;
    }

    public void setEpisodeNo(Integer episodeNo) {
        this.episodeNo = episodeNo;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(LocalDateTime startedAt) {
        this.startedAt = startedAt;
    }

    public LocalDateTime getLastAt() {
        return lastAt;
    }

    public void setLastAt(LocalDateTime lastAt) {
        this.lastAt = lastAt;
    }

    public Integer getMaxPositionSec() {
        return maxPositionSec;
    }

    public void setMaxPositionSec(Integer maxPositionSec) {
        this.maxPositionSec = maxPositionSec;
    }

    public Integer getDurationSec() {
        return durationSec;
    }

    public void setDurationSec(Integer durationSec) {
        this.durationSec = durationSec;
    }

    public Integer getFinished() {
        return finished;
    }

    public void setFinished(Integer finished) {
        this.finished = finished;
    }
}