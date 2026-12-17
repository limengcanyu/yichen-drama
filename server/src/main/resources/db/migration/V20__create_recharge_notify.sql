-- P19-03 支付渠道异步通知留痕
-- 成功和失败都落库：金额或金币对不上时，这是能查到「渠道到底说了什么」的唯一证据
CREATE TABLE recharge_notify
(
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    channel        VARCHAR(16)     NOT NULL COMMENT '渠道码，如 ALIPAY / MOCK',
    order_no       VARCHAR(32)     NOT NULL DEFAULT '' COMMENT '平台单号（解析出来才填）',
    channel_no     VARCHAR(64)     NOT NULL DEFAULT '' COMMENT '渠道流水号',
    amount_cents   BIGINT          NOT NULL DEFAULT 0 COMMENT '通知里的实付金额（分）',
    sign_result    VARCHAR(16)     NOT NULL DEFAULT '' COMMENT 'PASS / INVALID',
    process_result VARCHAR(24)     NOT NULL DEFAULT '' COMMENT 'PAID / ALREADY_PAID / AMOUNT_MISMATCH / REJECTED / IGNORED / NOT_FOUND',
    raw_body       VARCHAR(4096)   NOT NULL DEFAULT '' COMMENT '原始参数（截断 4KB）',
    created_at     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_notify_order (order_no),
    KEY idx_notify_created (created_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='支付渠道异步通知留痕';