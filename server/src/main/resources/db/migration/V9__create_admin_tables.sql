-- P5-01 后台账号与审计：与观众端 app_user 完全隔离
CREATE TABLE admin_user
(
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    username      VARCHAR(32)     NOT NULL COMMENT '登录名',
    password_hash VARCHAR(200)    NOT NULL COMMENT 'PBKDF2-SHA256 哈希，含迭代次数与盐',
    display_name  VARCHAR(32)     NOT NULL DEFAULT '' COMMENT '显示名',
    role          VARCHAR(16)     NOT NULL DEFAULT 'OPERATOR' COMMENT 'SUPER_ADMIN / OPERATOR',
    status        TINYINT         NOT NULL DEFAULT 1 COMMENT '1 正常 2 停用',
    last_login_at DATETIME(3)              DEFAULT NULL COMMENT '最近登录时间',
    created_at    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_admin_user_username (username)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='后台账号';

CREATE TABLE admin_audit_log
(
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    admin_id    BIGINT UNSIGNED NOT NULL COMMENT '操作人 ID',
    admin_name  VARCHAR(32)     NOT NULL DEFAULT '' COMMENT '操作人名称（冗余，账号改名不影响历史）',
    action      VARCHAR(64)     NOT NULL COMMENT '动作，如 DRAMA_PUBLISH / EPISODE_SHELVE',
    target_type VARCHAR(32)     NOT NULL DEFAULT '' COMMENT '对象类型，如 DRAMA / EPISODE',
    target_id   VARCHAR(64)     NOT NULL DEFAULT '' COMMENT '对象 ID',
    detail      VARCHAR(500)    NOT NULL DEFAULT '' COMMENT '可读说明',
    ip          VARCHAR(45)     NOT NULL DEFAULT '' COMMENT '来源 IP',
    created_at  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '操作时间',
    PRIMARY KEY (id),
    KEY idx_admin_audit_admin (admin_id, created_at),
    KEY idx_admin_audit_target (target_type, target_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='后台操作日志';