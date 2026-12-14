-- 本地演示数据：3 分类 / 6 部剧（1 部草稿）/ 13 集 / 3 个专题（1 个草稿）
-- 用法：./scripts/seed_all.sh          （推荐：灌元数据后自动生成样片并转码，剧集变成可播）
--      或只灌元数据：docker exec -i yc-mysql mysql -uroot -proot_pwd --default-character-set=utf8mb4 yichen_drama < scripts/seed_demo.sql
-- 注意：
--   1. 集成测试会清空 category/drama/episode，跑完测试需要重新灌一次。
--   2. 本文件只写元数据，不写对象存储里的视频，所以剧集状态一律是 0（待转码）。
--      只灌这里、不跑 seed_media.sh 时，页面能打开但点播放会提示「这一集还在转码」——
--      这是真实状态，不是 bug。

DELETE FROM collection_item;
DELETE FROM collection;
DELETE FROM episode;
DELETE FROM drama;
DELETE FROM category;

INSERT INTO category (id, name, sort, status) VALUES
  (1, '逆袭', 1, 1),
  (2, '甜宠', 2, 1),
  (3, '悬疑', 3, 1);

INSERT INTO drama (id, title, slug, subtitle, category_id, total_episodes, heat, hot_score, status, published_at) VALUES
  (9301, '隐婚总裁请签字', 'demo-9301', '落魄千金闪婚顶流', 1, 3, 1200, 900, 1, '2026-12-01 10:00:00'),
  (9302, '重生之我在都市当大佬', 'demo-9302', '一夜暴富的代价', 1, 2, 800, 600, 1, '2026-12-05 10:00:00'),
  (9303, '未上线试播剧', 'demo-9303', '草稿', 2, 1, 0, 0, 0, NULL),
  (9304, '闪婚老公是首富', 'demo-9304', '一纸婚约藏了三年', 2, 2, 1500, 1100, 1, '2026-12-08 10:00:00'),
  (9305, '萌宝来袭：爹地宠上天', 'demo-9305', '五年前的那晚有后续', 2, 2, 600, 420, 1, '2026-11-20 10:00:00'),
  (9306, '午夜来电', 'demo-9306', '每个午夜都响三声', 3, 3, 950, 700, 1, '2026-12-10 10:00:00');

-- status=0 待转码、source_key 为空：等 seed_media.sh 上传样片后由 Worker 置 1（就绪）并回填真实时长
INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status, source_key) VALUES
  (9301, 1, '第一集 契约', 0, 1, 0, 0, NULL),
  (9301, 2, '第二集 反转', 0, 0, 30, 0, NULL),
  (9301, 3, '第三集 真相', 0, 0, 30, 0, NULL),
  (9302, 1, '第一集 重启', 0, 1, 0, 0, NULL),
  (9302, 2, '第二集 暴富', 0, 0, 30, 0, NULL),
  (9303, 1, '第一集 试播', 0, 1, 0, 0, NULL),
  (9304, 1, '第一集 契约婚姻', 0, 1, 0, 0, NULL),
  (9304, 2, '第二集 首富现身', 0, 0, 30, 0, NULL),
  (9305, 1, '第一集 五年前', 0, 1, 0, 0, NULL),
  (9305, 2, '第二集 认亲', 0, 0, 30, 0, NULL),
  (9306, 1, '第一集 三声铃响', 0, 1, 0, 0, NULL),
  (9306, 2, '第二集 无人接听', 0, 0, 30, 0, NULL),
  (9306, 3, '第三集 回拨', 0, 0, 30, 0, NULL);

-- 专题：运营手排的顺序，不是算法排的。9403 是草稿专题，观众端看不到。
-- 成员只放已上线的剧（9303 是草稿，不进专题）；封面取封面剧的首图，没有单独图片资产。
INSERT INTO collection (id, name, summary, cover_drama_id, sort, status) VALUES
  (9401, '先婚后爱', '先说结婚，后说爱你', 9304, 10, 1),
  (9402, '逆袭爽剧', '三分钟一反转，爽到最后一集', 9302, 20, 1),
  (9403, '深夜悬疑', '关灯再看，别回头', 9306, 30, 0);

INSERT INTO collection_item (collection_id, drama_id, sort) VALUES
  (9401, 9304, 10),
  (9401, 9301, 20),
  (9401, 9305, 30),
  (9402, 9302, 10),
  (9402, 9301, 20),
  (9403, 9306, 10),
  (9403, 9302, 20);
