-- P10-03 用户分群的演示数据（本地验收用，不进入 Flyway，不要在生产执行）
-- 分群以 app_user 为左表，而 demo-play-log.sql 的 9001–9600 刻意不落注册表，
-- 所以这里单独造 60 个注册用户，让五档、五群都有人。
--
-- 人群分布（合计 60）：
--   8001–8010、8031–8040  沉默（20 人）：注册了但没看也没充
--   8011–8030             只看不付（20 人）：有播放、无订单
--   8041–8045             充值未消费（5 人）：5 元，零解锁
--   8046–8050             轻度（5 人）：10 元，解锁 1 集
--   8051–8055             轻度/未消费（5 人）：60 元，其中 8051–8053 解锁 2 集
--   8056–8060             重度（5 人）：120 元，解锁 3 集
--
-- 可重复执行：先删这 60 个 uid 在四张表里的记录。

DELETE FROM play_log WHERE uid BETWEEN 8001 AND 8060;
DELETE FROM unlock_record WHERE uid BETWEEN 8001 AND 8060;
-- 两条口径都删：本脚本自己的订单，以及 demo-app-event.sql 顺手给这批演示用户补的订单
-- （后者 order_no 是 `yc-demo-` 前缀，不删会让同样执行两遍后金额翻倍）
DELETE FROM recharge_order WHERE order_no LIKE 'yc-demo-seg-%' OR uid BETWEEN 8001 AND 8060;
DELETE FROM app_user WHERE id BETWEEN 8001 AND 8060;

INSERT INTO app_user (id, phone, nickname, status, deleted, created_at, updated_at)
WITH RECURSIVE seq (n) AS (
    SELECT 0 UNION ALL SELECT n + 1 FROM seq WHERE n < 59
)
SELECT 8001 + n,
       CONCAT('138', LPAD(80000 + n, 8, '0')),
       CONCAT('演示用户', 8001 + n),
       1, 0,
       DATE_SUB(NOW(3), INTERVAL (n * 3) DAY),
       NOW(3)
FROM seq;

-- 只看不付：8011–8030 各播一次第 1 集
INSERT INTO play_log (uid, drama_id, episode_id, episode_no, started_at, last_at,
                      max_position_sec, duration_sec, finished)
WITH RECURSIVE seq (n) AS (
    SELECT 0 UNION ALL SELECT n + 1 FROM seq WHERE n < 19
)
SELECT 8011 + n, e.drama_id, e.id, e.no,
       DATE_SUB(NOW(3), INTERVAL n DAY), DATE_SUB(NOW(3), INTERVAL n DAY),
       18, 30, 0
FROM seq
JOIN episode e ON e.drama_id = 9301 AND e.no = 1;

-- 订单：8041–8045 5 元、8046–8050 10 元、8051–8055 60 元、8056–8060 120 元
INSERT INTO recharge_order (order_no, uid, package_id, coins, amount_cents, channel, status,
                            created_at, paid_at)
WITH RECURSIVE seq (n) AS (
    SELECT 0 UNION ALL SELECT n + 1 FROM seq WHERE n < 19
)
SELECT CONCAT('yc-demo-seg-', 8041 + n), 8041 + n, 1, 60,
       CASE WHEN n < 5 THEN 500 WHEN n < 10 THEN 1000 WHEN n < 15 THEN 6000 ELSE 12000 END,
       'MOCK', 1,
       DATE_SUB(NOW(3), INTERVAL (n % 14) DAY),
       DATE_SUB(NOW(3), INTERVAL (n % 14) DAY)
FROM seq;

-- 解锁：8046–8050 解锁第 1 集；8051–8053 解锁前 2 集；8056–8060 解锁前 3 集
INSERT INTO unlock_record (uid, drama_id, episode_id, episode_no, coin_price, created_at)
WITH RECURSIVE seq (n) AS (
    SELECT 0 UNION ALL SELECT n + 1 FROM seq WHERE n < 4
)
SELECT 8046 + n, e.drama_id, e.id, e.no, 30, NOW(3)
FROM seq
JOIN episode e ON e.drama_id = 9301 AND e.no = 1;

INSERT INTO unlock_record (uid, drama_id, episode_id, episode_no, coin_price, created_at)
WITH RECURSIVE seq (n) AS (
    SELECT 0 UNION ALL SELECT n + 1 FROM seq WHERE n < 2
)
SELECT 8051 + n, e.drama_id, e.id, e.no, 30, NOW(3)
FROM seq
JOIN episode e ON e.drama_id = 9301 AND e.no <= 2;

INSERT INTO unlock_record (uid, drama_id, episode_id, episode_no, coin_price, created_at)
WITH RECURSIVE seq (n) AS (
    SELECT 0 UNION ALL SELECT n + 1 FROM seq WHERE n < 4
)
SELECT 8056 + n, e.drama_id, e.id, e.no, 30, NOW(3)
FROM seq
JOIN episode e ON e.drama_id = 9301 AND e.no <= 3;

SELECT 'app_user' AS tbl, COUNT(*) AS rows_now FROM app_user WHERE id BETWEEN 8001 AND 8060
UNION ALL
SELECT 'play_log', COUNT(*) FROM play_log WHERE uid BETWEEN 8001 AND 8060
UNION ALL
SELECT 'unlock_record', COUNT(*) FROM unlock_record WHERE uid BETWEEN 8001 AND 8060
UNION ALL
SELECT 'recharge_order', COUNT(*) FROM recharge_order WHERE order_no LIKE 'yc-demo-seg-%';