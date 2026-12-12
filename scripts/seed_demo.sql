-- 本地演示数据：3 分类 / 6 部剧（1 部草稿）/ 9 集
-- 用法：docker exec -i yc-mysql mysql -uroot -proot_pwd --default-character-set=utf8mb4 yichen_drama < scripts/seed_demo.sql
-- 注意：集成测试会清空 category/drama/episode，跑完测试需要重新灌一次。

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

INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status, source_key) VALUES
  (9301, 1, '第一集 契约', 120, 1, 0, 1, 'src/9301/1.mp4'),
  (9301, 2, '第二集 反转', 120, 0, 30, 1, 'src/9301/2.mp4'),
  (9301, 3, '第三集 真相', 110, 0, 30, 0, 'src/9301/3.mp4'),
  (9302, 1, '第一集 重启', 100, 1, 0, 1, 'src/9302/1.mp4'),
  (9304, 1, '第一集 契约婚姻', 105, 1, 0, 1, 'src/9304/1.mp4'),
  (9304, 2, '第二集 首富现身', 108, 0, 30, 1, 'src/9304/2.mp4'),
  (9305, 1, '第一集 五年前', 98, 1, 0, 1, 'src/9305/1.mp4'),
  (9305, 2, '第二集 认亲', 102, 0, 30, 1, 'src/9305/2.mp4'),
  (9306, 1, '第一集 三声铃响', 96, 1, 0, 1, 'src/9306/1.mp4'),
  (9306, 2, '第二集 无人接听', 99, 0, 30, 1, 'src/9306/2.mp4');
