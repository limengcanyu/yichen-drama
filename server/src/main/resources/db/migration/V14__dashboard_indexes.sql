-- P6-08 看板聚合查询的索引
--
-- 背景：insight/admin/mapper/DashboardMapper 的看板查询全部是「时间范围 + 按 drama_id 分组」，
-- 而现有索引的最左列都是业务 ID：
--   unlock_record  idx_unlock_uid_created      (uid, created_at)
--   unlock_record  uk_unlock_uid_episode       (uid, episode_id)
--   play_log       idx_play_log_uid_started    (uid, started_at)
--   play_log       idx_play_log_drama_started  (drama_id, started_at)
--   recharge_order idx_recharge_status_expire  (status, expire_at)
-- 时间条件落在第二列，用不上；查询会退化成全表扫描（play_log 还要扫全部分区）。
-- 数据量小时无感，play_log 上百万行后打开看板就会占满连接池，并拖慢同库的播放写入。
--
-- 注意：play_log 是 RANGE COLUMNS 分区表，加索引会重建所有分区。本地数据量小可忽略；
-- 生产必须在低峰执行，并预留与表大小相称的锁表时间。

ALTER TABLE unlock_record
    ADD INDEX idx_unlock_created_drama (created_at, drama_id);

ALTER TABLE play_log
    ADD INDEX idx_play_log_started_drama (started_at, drama_id);

-- status 等值在前、paid_at 范围在后，命中后不需回表过滤状态
ALTER TABLE recharge_order
    ADD INDEX idx_recharge_status_paid (status, paid_at);