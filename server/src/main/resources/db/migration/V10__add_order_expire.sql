-- P4-05 订单超时关单：待支付单必须有有效期
-- 历史数据 expire_at 留空表示不过期，不批量补，避免一次性关掉老单
ALTER TABLE recharge_order
    ADD COLUMN expire_at DATETIME(3) DEFAULT NULL COMMENT '支付截止时间，空表示不过期' AFTER paid_at;

ALTER TABLE recharge_order
    ADD KEY idx_recharge_status_expire (status, expire_at);