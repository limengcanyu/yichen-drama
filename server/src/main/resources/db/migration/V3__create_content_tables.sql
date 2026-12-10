-- P2-01 内容域：分类、剧、集；并给 app_user 补齐头像与最近登录
CREATE TABLE category
(
    id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    name       VARCHAR(32)     NOT NULL COMMENT '分类名',
    sort       INT             NOT NULL DEFAULT 0 COMMENT '展示顺序，小的在前',
    status     TINYINT         NOT NULL DEFAULT 1 COMMENT '1 启用 2 停用',
    created_at DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_category_name (name),
    KEY idx_category_status_sort (status, sort)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='分类';

CREATE TABLE drama
(
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    title          VARCHAR(64)     NOT NULL COMMENT '剧名',
    slug           VARCHAR(64)     NOT NULL COMMENT '英文短标识',
    subtitle       VARCHAR(128)             DEFAULT NULL COMMENT '一句话卖点',
    category_id    BIGINT UNSIGNED          DEFAULT NULL COMMENT '分类 ID',
    cover_key      VARCHAR(255)             DEFAULT NULL COMMENT '封面对象 key',
    description    VARCHAR(2000)            DEFAULT NULL COMMENT '简介',
    total_episodes INT             NOT NULL DEFAULT 0 COMMENT '总集数',
    heat           BIGINT          NOT NULL DEFAULT 0 COMMENT '累计热度',
    hot_score      INT             NOT NULL DEFAULT 0 COMMENT '排序分（热度+时间衰减）',
    status         TINYINT         NOT NULL DEFAULT 0 COMMENT '0 草稿 1 上线 2 下线',
    published_at   DATETIME(3)              DEFAULT NULL COMMENT '首次上线时间',
    created_at     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_drama_slug (slug),
    KEY idx_drama_status_hot (status, hot_score),
    KEY idx_drama_category (category_id, status)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='剧';

CREATE TABLE episode
(
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    drama_id     BIGINT UNSIGNED NOT NULL COMMENT '所属剧 ID',
    no           INT             NOT NULL COMMENT '集号，从 1 开始',
    title        VARCHAR(64)              DEFAULT NULL COMMENT '集标题',
    duration_sec INT             NOT NULL DEFAULT 0 COMMENT '时长（秒），转码后回填',
    free         TINYINT         NOT NULL DEFAULT 0 COMMENT '1 免费 0 需解锁',
    coin_price   BIGINT          NOT NULL DEFAULT 0 COMMENT '解锁单价（金币）',
    source_key   VARCHAR(255)             DEFAULT NULL COMMENT '源片对象 key',
    status       TINYINT         NOT NULL DEFAULT 0 COMMENT '0 待转码 1 可播 2 转码失败 3 已下架',
    created_at   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_episode_drama_no (drama_id, no),
    KEY idx_episode_drama_status (drama_id, status)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='集';

ALTER TABLE app_user
    ADD COLUMN avatar_key    VARCHAR(255) DEFAULT NULL COMMENT '头像对象 key' AFTER nickname,
    ADD COLUMN last_login_at DATETIME(3)  DEFAULT NULL COMMENT '最近登录时间' AFTER status;