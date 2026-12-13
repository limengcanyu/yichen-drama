-- P10-02 演示埋点：让付费墙漏斗有可看的衰减曲线
-- 依赖 scripts/demo-play-log.sql 先跑过（需要 30 天的 play_log）
-- 可重复执行：先清掉本脚本负责的三类事件，再按播放记录派生
--
-- 造数思路（真实漏斗的形状）：
--   detail_view   = 播放过的用户 + 一批「只点进详情、没播放」的用户（uid + 3000，避免与真实用户撞号）
--   paywall_show  = 播放过付费集（episode_no >= 2）的用户
--   unlock_click  = 看过付费墙、点了解锁的人（按 uid 取模留 80%，模拟「点了取消」）
--   unlock_success / 充值沿用业务表，不埋点

DELETE FROM app_event WHERE name IN ('detail_view', 'paywall_show', 'unlock_click');

INSERT INTO app_event (uid, name, drama_id, episode_no, page, created_at)
SELECT DISTINCT uid, 'detail_view', drama_id, 0, 'detail', started_at
FROM play_log
WHERE started_at >= DATE_SUB(CURDATE(), INTERVAL 30 DAY);

INSERT INTO app_event (uid, name, drama_id, episode_no, page, created_at)
SELECT DISTINCT uid + 3000, 'detail_view', drama_id, 0, 'detail', started_at
FROM play_log
WHERE started_at >= DATE_SUB(CURDATE(), INTERVAL 30 DAY)
  AND id % 3 = 0;

INSERT INTO app_event (uid, name, drama_id, episode_no, page, created_at)
SELECT DISTINCT uid, 'paywall_show', drama_id, episode_no, 'play', started_at
FROM play_log
WHERE episode_no >= 2
  AND started_at >= DATE_SUB(CURDATE(), INTERVAL 30 DAY);

INSERT INTO app_event (uid, name, drama_id, episode_no, page, created_at)
SELECT DISTINCT uid, 'unlock_click', drama_id, episode_no, 'play', started_at
FROM play_log
WHERE episode_no >= 2
  AND uid % 5 <> 0
  AND started_at >= DATE_SUB(CURDATE(), INTERVAL 30 DAY);
-- 充值：解锁过的人里 40% 有已支付订单（充值本身不区分剧，只为让最后一步有数）
DELETE FROM recharge_order WHERE order_no LIKE 'yc-demo-%';

INSERT INTO recharge_order (order_no, uid, package_id, coins, amount_cents, channel, status, paid_at)
SELECT CONCAT('yc-demo-', t.uid, '-', t.drama_id), t.uid, 1, 300, 3000, 'MOCK', 1,
       DATE_SUB(NOW(3), INTERVAL (t.uid % 20) DAY)
FROM (SELECT DISTINCT uid, drama_id FROM unlock_record
      WHERE created_at >= DATE_SUB(CURDATE(), INTERVAL 30 DAY)) t
WHERE t.uid % 5 IN (1, 2);
