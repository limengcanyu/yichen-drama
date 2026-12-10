-- P0 基线：只建一张表用于验证 Flyway 与数据访问链路，业务表在 P2 落地。
-- 注意：deleted 软删与 phone 唯一索引在建正式用户表时需要一并设计（软删后是否释放号码）。

CREATE TABLE app_user
(
    id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    phone      VARCHAR(20)     NOT NULL COMMENT '手机号，展示层脱敏',
    nickname   VARCHAR(32)              DEFAULT NULL COMMENT '昵称',
    status     TINYINT         NOT NULL DEFAULT 1 COMMENT '1 正常 2 封禁',
    created_at DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    deleted    TINYINT         NOT NULL DEFAULT 0 COMMENT '0 未删 1 已删',
    PRIMARY KEY (id),
    UNIQUE KEY uk_app_user_phone (phone)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='用户';