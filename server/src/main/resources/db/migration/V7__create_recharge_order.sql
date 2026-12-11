-- P4-02 充值订单：一条记录 = 用户充一笔金币的支付单
-- 发币靠 coin_flow 的 (RECHARGE, order_no) 唯一键兜底，回调重复只认第一次
CREATE TABLE recharge_order
(
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    order_no     VARCHAR(32)     NOT NULL COMMENT '平台订单号',
    uid          BIGINT UNSIGNED NOT NULL COMMENT '用户 ID',
    package_id   INT             NOT NULL COMMENT '套餐 ID',
    coins        BIGINT          NOT NULL COMMENT '到账金币数',
    amount_cents BIGINT          NOT NULL COMMENT '应付金额（分）',
    channel      VARCHAR(16)     NOT NULL DEFAULT 'MOCK' COMMENT '支付渠道：MOCK / WXPAY / ALIPAY',
    channel_no   VARCHAR(64)              DEFAULT NULL COMMENT '渠道流水号，回调回填',
    status       TINYINT         NOT NULL DEFAULT 0 COMMENT '0 待支付 1 已支付 2 已关闭',
    created_at   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '下单时间',
    paid_at      DATETIME(3)              DEFAULT NULL COMMENT '支付成功时间',
    updated_at   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_recharge_order_no (order_no),
    UNIQUE KEY uk_recharge_channel_no (channel, channel_no),
    KEY idx_recharge_uid_created (uid, created_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='充值订单';
