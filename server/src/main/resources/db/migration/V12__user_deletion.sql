-- P6-02 自助注销：记录注销时间；status 增加 3=已注销
ALTER TABLE app_user
    MODIFY COLUMN status TINYINT NOT NULL DEFAULT 1 COMMENT '1 正常 2 封禁 3 已注销',
    ADD COLUMN deleted_at DATETIME(3) DEFAULT NULL COMMENT '注销时间，未注销为 NULL' AFTER status;