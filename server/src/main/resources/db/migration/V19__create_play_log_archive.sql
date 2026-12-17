-- P19-02 play_log 过期分区归档台账
-- 一行 = 一次归档尝试：成功记 SUCCEEDED，失败也留痕（fail_reason），便于后台看到「为什么这个分区还没删」
-- month 用 archive_month 避免与 MySQL 的 MONTH() 函数名混淆
CREATE TABLE play_log_archive
(
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    archive_month CHAR(7)        NOT NULL COMMENT '归档月份 yyyy-MM（与分区月份一致）',
    partition_name VARCHAR(16)   NOT NULL COMMENT '分区名，如 p202606',
    object_key   VARCHAR(512)    NOT NULL COMMENT '对象存储 key',
    row_count    BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '导出行数',
    byte_size    BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT 'gzip 后字节数',
    sha256       CHAR(64)        NOT NULL DEFAULT '' COMMENT '归档文件校验和',
    status       VARCHAR(16)     NOT NULL COMMENT 'SUCCEEDED / FAILED',
    fail_reason  VARCHAR(500)    NOT NULL DEFAULT '' COMMENT '失败摘要，完整栈在日志',
    created_at   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_archive_month_status (archive_month, status),
    KEY idx_archive_created (created_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='play_log 过期分区归档台账';