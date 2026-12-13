-- 单剧洞察的本地演示数据（P10-01 验收用），不进入 Flyway，不要在生产执行。
-- 造 30 天、跨 6 部已上线剧的播放与解锁，uid 9001–9600 为演示用户（不落 app_user，仅用于看板）。
-- 漏斗是刻意造的：第 1 集 100%，第 2 集约 55%，第 3 集约 30%。
-- 可重复执行：先清掉演示 uid 的记录。

DELETE FROM unlock_record WHERE uid BETWEEN 9001 AND 9600;
DELETE FROM play_log WHERE uid BETWEEN 9001 AND 9600;

-- 播放：每天每剧每集，人数随集号衰减；完播约 2/3，未完播的进度落在 20%–60%
INSERT INTO play_log (uid, drama_id, episode_id, episode_no, started_at, last_at,
                      max_position_sec, duration_sec, finished)
WITH RECURSIVE day_seq (d) AS (
    SELECT 0 UNION ALL SELECT d + 1 FROM day_seq WHERE d < 29
),
slot (k) AS (
    SELECT 0 UNION ALL SELECT k + 1 FROM slot WHERE k < 11
),
daily AS (
    SELECT dr.id AS drama_id, s.d AS day_off, 3 + ((s.d * 7 + dr.id) % 9) AS users
    FROM drama dr
    JOIN day_seq s
    WHERE dr.status = 1
),
ep AS (
    -- 不按 e.status 过滤：这里是「历史播放记录」，集当前是待转码（status = 0）
    -- 也照样播过；按状态过滤会让刚灌完元数据的空库造不出任何数据。
    SELECT e.id AS episode_id, e.drama_id, e.no, GREATEST(e.duration_sec, 30) AS duration
    FROM episode e
)
SELECT
    9001 + ((b.day_off * 37 + k.k * 11) % 600) AS uid,
    b.drama_id,
    e.episode_id,
    e.no,
    TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL b.day_off DAY),
              MAKETIME(9 + (k.k % 12), (k.k * 7) % 60, 0)) AS started_at,
    TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL b.day_off DAY),
              MAKETIME(9 + (k.k % 12), (k.k * 7) % 60, 0)) AS last_at,
    CASE WHEN k.k % 3 = 0
         THEN FLOOR(e.duration * (0.2 + (k.k % 5) * 0.1))
         ELSE e.duration END AS max_position_sec,
    e.duration AS duration_sec,
    CASE WHEN k.k % 3 = 0 THEN 0 ELSE 1 END AS finished
FROM daily b
JOIN ep e ON e.drama_id = b.drama_id
JOIN slot k ON k.k < CEIL(b.users * CASE e.no WHEN 1 THEN 1.0 WHEN 2 THEN 0.55 ELSE 0.3 END);

-- 解锁：只对付费集，且只有一部分人；同一用户同一集只留一条（取最早一次）
INSERT INTO unlock_record (uid, drama_id, episode_id, episode_no, coin_price, created_at)
WITH RECURSIVE day_seq (d) AS (
    SELECT 0 UNION ALL SELECT d + 1 FROM day_seq WHERE d < 29
),
slot (k) AS (
    SELECT 0 UNION ALL SELECT k + 1 FROM slot WHERE k < 11
),
daily AS (
    SELECT dr.id AS drama_id, s.d AS day_off, 3 + ((s.d * 7 + dr.id) % 9) AS users
    FROM drama dr
    JOIN day_seq s
    WHERE dr.status = 1
),
raw AS (
    SELECT
        9001 + ((b.day_off * 37 + k.k * 11) % 600) AS uid,
        b.drama_id,
        e.id AS episode_id,
        e.no AS episode_no,
        e.coin_price,
        TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL b.day_off DAY),
                  MAKETIME(9 + (k.k % 12), (k.k * 7) % 60, 0)) AS started_at
    FROM daily b
    JOIN episode e ON e.drama_id = b.drama_id AND e.free = 0
    JOIN slot k ON k.k < CEIL(b.users * 0.35)
)
SELECT uid, drama_id, episode_id, episode_no, coin_price, MIN(started_at)
FROM raw
GROUP BY uid, drama_id, episode_id, episode_no, coin_price;

SELECT 'play_log' AS tbl, COUNT(*) AS rows_now FROM play_log WHERE uid BETWEEN 9001 AND 9600
UNION ALL
SELECT 'unlock_record', COUNT(*) FROM unlock_record WHERE uid BETWEEN 9001 AND 9600;