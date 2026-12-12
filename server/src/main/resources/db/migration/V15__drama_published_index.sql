-- P7-01 新剧榜：按发布时间排序，现有索引只有 (status, hot_score)，用不上
-- 同一索引也服务首页「最新」排序
ALTER TABLE drama
    ADD KEY idx_drama_status_published (status, published_at);
