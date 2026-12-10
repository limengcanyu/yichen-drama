-- P1-02 转码任务表：Worker 抢占与重试的状态载体
CREATE TABLE transcode_task
(
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    drama_id    BIGINT UNSIGNED NOT NULL COMMENT '剧 ID',
    episode_no  INT             NOT NULL COMMENT '集号，从 1 开始',
    source_key  VARCHAR(255)    NOT NULL COMMENT '源文件对象 key',
    status      TINYINT         NOT NULL DEFAULT 0 COMMENT '0 待处理 1 处理中 2 成功 3 失败',
    retry_count INT             NOT NULL DEFAULT 0 COMMENT '已重试次数',
    error_msg   VARCHAR(500)             DEFAULT NULL COMMENT '最后一次失败原因',
    started_at  DATETIME(3)              DEFAULT NULL COMMENT '开始处理时间',
    finished_at DATETIME(3)              DEFAULT NULL COMMENT '结束时间',
    created_at  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_transcode_task_status (status, id),
    KEY idx_transcode_task_drama (drama_id, episode_no)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='转码任务';