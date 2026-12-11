-- P3-02 追剧收藏：一条记录 = 某用户收藏了某部剧
-- 取消收藏走软删（deleted=1），再加回来把同一行翻回 0，保证唯一键始终成立。
CREATE TABLE favorite
(
    id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    uid        BIGINT UNSIGNED NOT NULL COMMENT '用户 ID',
    drama_id   BIGINT UNSIGNED NOT NULL COMMENT '剧 ID',
    deleted    TINYINT         NOT NULL DEFAULT 0 COMMENT '1 已取消 0 收藏中',
    created_at DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '首次收藏时间',
    updated_at DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_favorite_uid_drama (uid, drama_id),
    KEY idx_favorite_uid_created (uid, created_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='追剧收藏';