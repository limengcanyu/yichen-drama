-- P15-01 专题：运营把一批已上线剧编成一组，按自己的顺序展示
-- 与 category 的区别：category 是「这剧属于什么」（一部剧一个），专题是「这次想推哪几部」（一部剧可进多个）

CREATE TABLE collection
(
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    name            VARCHAR(32)     NOT NULL COMMENT '专题名',
    summary         VARCHAR(120)             DEFAULT NULL COMMENT '一句话文案',
    cover_drama_id  BIGINT UNSIGNED          DEFAULT NULL COMMENT '封面取哪部剧；空则取排第一的成员',
    sort            INT             NOT NULL DEFAULT 0 COMMENT '专题间顺序，小的在前',
    status          TINYINT         NOT NULL DEFAULT 0 COMMENT '0 草稿 1 上架',
    created_at      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_collection_status_sort (status, sort)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='专题';

CREATE TABLE collection_item
(
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    collection_id BIGINT UNSIGNED NOT NULL COMMENT '专题 ID',
    drama_id      BIGINT UNSIGNED NOT NULL COMMENT '剧 ID',
    sort          INT             NOT NULL DEFAULT 0 COMMENT '专题内顺序，小的在前',
    created_at    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '入列时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_item_collection_drama (collection_id, drama_id),
    KEY idx_item_collection_sort (collection_id, sort)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT ='专题成员';