-- P3-01 播放进度：一条记录 = 某用户看某集的最新位置
-- 明细流水（play_log）按 04 设计 D-05 延后到 P4，且按月分区，这里不建。
CREATE TABLE play_record
(
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    uid          BIGINT UNSIGNED NOT NULL COMMENT '用户 ID',
    drama_id     BIGINT UNSIGNED NOT NULL COMMENT '剧 ID（冗余，历史列表免 join）',
    episode_id   BIGINT UNSIGNED NOT NULL COMMENT '集 ID',
    episode_no   INT             NOT NULL COMMENT '集号（冗余）',
    position_sec INT             NOT NULL DEFAULT 0 COMMENT '已看到第几秒',
    duration_sec INT             NOT NULL DEFAULT 0 COMMENT '该集总时长（秒）',
    finished     TINYINT         NOT NULL DEFAULT 0 COMMENT '1 看完 0 未看完',
    created_at   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_play_record_uid_episode (uid, episode_id),
    KEY idx_play_record_uid_updated (uid, updated_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='播放进度';
