-- P10-02 付费墙漏斗：前端行为埋点，只存服务端白名单里的事件
-- 不分区：事件量远小于 play_log（一行 = 一次点击/曝光，不是会话级上报），先按索引查
-- 保留期不做自动 TTL，见 docs/design/P10-02 的 D-10
CREATE TABLE app_event
(
    id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    uid        BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '用户 ID，0 表示未登录',
    name       VARCHAR(32)     NOT NULL COMMENT '事件名：detail_view / paywall_show / unlock_click / recharge_click',
    drama_id   BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '剧 ID，0 表示与剧无关',
    episode_no INT             NOT NULL DEFAULT 0 COMMENT '集号，0 表示不在具体集上',
    page       VARCHAR(32)     NOT NULL DEFAULT '' COMMENT '上报页面：home / detail / play / wallet',
    created_at DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '发生时间',
    PRIMARY KEY (id),
    KEY idx_event_name_time (name, created_at),
    KEY idx_event_drama_time (drama_id, created_at),
    KEY idx_event_uid_time (uid, created_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='前端行为埋点（白名单事件）';