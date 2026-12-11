-- P3-04 金币与解锁：账户（余额快照）、流水（余额的唯一推导来源）、解锁记录
-- 余额变动只能走 coin_flow + 条件更新，禁止直接写 balance = 新值（见 docs/06）。
CREATE TABLE coin_account
(
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    uid          BIGINT UNSIGNED NOT NULL COMMENT '用户 ID',
    balance      BIGINT          NOT NULL DEFAULT 0 COMMENT '当前余额（金币个数）',
    total_earned BIGINT          NOT NULL DEFAULT 0 COMMENT '累计获得',
    total_spent  BIGINT          NOT NULL DEFAULT 0 COMMENT '累计消耗',
    version      BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    created_at   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_coin_account_uid (uid)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='金币账户';

CREATE TABLE coin_flow
(
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    uid           BIGINT UNSIGNED NOT NULL COMMENT '用户 ID',
    biz_type      VARCHAR(32)     NOT NULL COMMENT '业务类型：REGISTER_GIFT / EPISODE_UNLOCK / RECHARGE',
    biz_id        VARCHAR(64)     NOT NULL COMMENT '业务主键，同类型内唯一，防重复发币扣币',
    amount        BIGINT          NOT NULL COMMENT '变动值，正为收入负为支出',
    balance_after BIGINT          NOT NULL COMMENT '变动后余额快照',
    remark        VARCHAR(128)    NOT NULL DEFAULT '' COMMENT '展示文案',
    created_at    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '发生时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_coin_flow_biz (biz_type, biz_id),
    KEY idx_coin_flow_uid_created (uid, created_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='金币流水';

CREATE TABLE unlock_record
(
    id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    uid        BIGINT UNSIGNED NOT NULL COMMENT '用户 ID',
    drama_id   BIGINT UNSIGNED NOT NULL COMMENT '剧 ID',
    episode_id BIGINT UNSIGNED NOT NULL COMMENT '集 ID',
    episode_no INT             NOT NULL COMMENT '集号（冗余，展示与排查用）',
    coin_price BIGINT          NOT NULL DEFAULT 0 COMMENT '当次实付金币，便于对账',
    created_at DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '解锁时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_unlock_uid_episode (uid, episode_id),
    KEY idx_unlock_uid_created (uid, created_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='剧集解锁记录';