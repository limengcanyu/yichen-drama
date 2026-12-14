-- P16-01 专题埋点：给已有事件表加专题维度，不新建表（D-79）
-- NOT NULL DEFAULT 0：老数据自动补 0，不用回填，也不用在查询里 COALESCE
-- 索引 (collection_id, created_at)：后台取数全是「某个专题 + 时间区间」，前缀等值 + 范围
ALTER TABLE app_event
    ADD COLUMN collection_id BIGINT UNSIGNED NOT NULL DEFAULT 0
        COMMENT '专题 ID，0 表示与专题无关' AFTER drama_id,
    ADD KEY idx_event_collection_time (collection_id, created_at);