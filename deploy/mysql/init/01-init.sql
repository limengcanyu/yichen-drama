-- 本地开发初始化：建库 + 应用账号（DML）与迁移账号（DDL）
-- 表结构由 Flyway 管理，此处不建业务表。

CREATE DATABASE IF NOT EXISTS yichen_drama
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;

CREATE USER IF NOT EXISTS 'yichen_app'@'%' IDENTIFIED BY 'yichen_app_pwd';
CREATE USER IF NOT EXISTS 'yichen_migrator'@'%' IDENTIFIED BY 'yichen_migrator_pwd';

GRANT SELECT, INSERT, UPDATE, DELETE ON yichen_drama.* TO 'yichen_app'@'%';
GRANT ALL PRIVILEGES ON yichen_drama.* TO 'yichen_migrator'@'%';

FLUSH PRIVILEGES;