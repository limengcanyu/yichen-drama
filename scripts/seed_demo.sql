-- 本地演示数据：3 分类 / 3 部剧（1 部草稿）/ 4 集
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
  (9303, '未上线试播剧', 'demo-9303', '草稿', 2, 1, 0, 0, 0, NULL);

INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status, source_key) VALUES
  (9301, 1, '第一集 契约', 120, 1, 0, 1, 'src/9301/1.mp4'),
  (9301, 2, '第二集 反转', 120, 0, 30, 1, 'src/9301/2.mp4'),
  (9301, 3, '第三集 真相', 110, 0, 30, 0, 'src/9301/3.mp4'),
  (9302, 1, '第一集 重启', 100, 1, 0, 1, 'src/9302/1.mp4');
