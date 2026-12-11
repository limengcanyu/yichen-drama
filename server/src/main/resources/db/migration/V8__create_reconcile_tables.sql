-- P4-04 对账：run 记每天跑了什么，diff 记每条偏差
-- 只读业务表，唯一的写入就是这两张表；绝不自动改余额
CREATE TABLE reconcile_run
(
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    biz_date        DATE            NOT NULL COMMENT '对账业务日',
    orders_checked  INT             NOT NULL DEFAULT 0 COMMENT '扫描订单数',
    flows_checked   INT             NOT NULL DEFAULT 0 COMMENT '扫描充值流水数',
    accounts_checked INT            NOT NULL DEFAULT 0 COMMENT '扫描金币账户数',
    diffs           INT             NOT NULL DEFAULT 0 COMMENT '本次差异数',
    started_at      DATETIME(3)     NOT NULL COMMENT '开始时间',
    finished_at     DATETIME(3)              DEFAULT NULL COMMENT '结束时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_reconcile_run_date (biz_date)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='对账运行记录';

CREATE TABLE reconcile_diff
(
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    biz_date    DATE            NOT NULL COMMENT '对账业务日',
    diff_type   VARCHAR(32)     NOT NULL COMMENT 'ORDER_WITHOUT_COIN / COIN_WITHOUT_ORDER / AMOUNT_MISMATCH / BALANCE_MISMATCH',
    ref_key     VARCHAR(64)     NOT NULL COMMENT '订单号或用户 ID，与 diff_type 一起定位',
    uid         BIGINT UNSIGNED          DEFAULT NULL COMMENT '涉及用户',
    expected    BIGINT          NOT NULL DEFAULT 0 COMMENT '应为（金币）',
    actual      BIGINT          NOT NULL DEFAULT 0 COMMENT '实际（金币）',
    detail      VARCHAR(255)             DEFAULT NULL COMMENT '可读说明',
    status      TINYINT         NOT NULL DEFAULT 0 COMMENT '0 待处理 1 已处理 2 已忽略',
    created_at  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '首次发现时间',
    updated_at  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最近一次发现时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_reconcile_diff (biz_date, diff_type, ref_key),
    KEY idx_reconcile_diff_status (status, biz_date)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='对账差异';