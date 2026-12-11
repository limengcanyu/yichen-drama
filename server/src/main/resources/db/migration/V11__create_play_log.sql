-- P3-07 播放明细：一行 = 一次播放会话，按月分区
-- 主键必须含分区键 started_at（MySQL 限制）；id 在最左保留自增
-- 分区预建到 2027-12，之后由 PlayLogPartitionJob 每月从 pmax 拆出并清理过期分区
CREATE TABLE play_log
(
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    uid              BIGINT UNSIGNED NOT NULL COMMENT '用户 ID',
    drama_id         BIGINT UNSIGNED NOT NULL COMMENT '剧 ID（冗余）',
    episode_id       BIGINT UNSIGNED NOT NULL COMMENT '集 ID',
    episode_no       INT             NOT NULL COMMENT '集号（冗余）',
    started_at       DATETIME(3)     NOT NULL COMMENT '会话开始时间（分区键）',
    last_at          DATETIME(3)     NOT NULL COMMENT '最近一次上报时间',
    max_position_sec INT             NOT NULL DEFAULT 0 COMMENT '会话内最远播放位置（秒）',
    duration_sec     INT             NOT NULL DEFAULT 0 COMMENT '该集时长（秒）',
    finished         TINYINT         NOT NULL DEFAULT 0 COMMENT '1 完播 0 未完成',
    PRIMARY KEY (id, started_at),
    KEY idx_play_log_drama_started (drama_id, started_at),
    KEY idx_play_log_uid_started (uid, started_at),
    KEY idx_play_log_episode_started (episode_id, started_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='播放明细（会话级，按月分区）'
PARTITION BY RANGE COLUMNS (started_at)
(
    PARTITION p202612 VALUES LESS THAN ('2027-01-01 00:00:00.000'),
    PARTITION p202701 VALUES LESS THAN ('2027-02-01 00:00:00.000'),
    PARTITION p202702 VALUES LESS THAN ('2027-03-01 00:00:00.000'),
    PARTITION p202703 VALUES LESS THAN ('2027-04-01 00:00:00.000'),
    PARTITION p202704 VALUES LESS THAN ('2027-05-01 00:00:00.000'),
    PARTITION p202705 VALUES LESS THAN ('2027-06-01 00:00:00.000'),
    PARTITION p202706 VALUES LESS THAN ('2027-07-01 00:00:00.000'),
    PARTITION p202707 VALUES LESS THAN ('2027-08-01 00:00:00.000'),
    PARTITION p202708 VALUES LESS THAN ('2027-09-01 00:00:00.000'),
    PARTITION p202709 VALUES LESS THAN ('2027-10-01 00:00:00.000'),
    PARTITION p202710 VALUES LESS THAN ('2027-11-01 00:00:00.000'),
    PARTITION p202711 VALUES LESS THAN ('2027-12-01 00:00:00.000'),
    PARTITION p202712 VALUES LESS THAN ('2028-01-01 00:00:00.000'),
    PARTITION pmax VALUES LESS THAN (MAXVALUE)
);
