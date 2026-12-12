-- P6-05 手机号加密存储
-- phone 降级为占位列：正常 enc:{id}、已注销 del:{id}；历史明文由应用启动后的回填任务改写。
-- 真正的检索与唯一约束走 phone_hash（HMAC-SHA256 十六进制），密文存 phone_cipher（AES-256-GCM）。
ALTER TABLE app_user
    MODIFY COLUMN phone VARCHAR(64) NOT NULL COMMENT '占位：enc:{id} 正常 / del:{id} 已注销；历史行可能仍是明文，回填后消失',
    ADD COLUMN phone_hash CHAR(64) DEFAULT NULL COMMENT '手机号 HMAC-SHA256 十六进制，检索与唯一约束'
        AFTER phone,
    ADD COLUMN phone_cipher VARCHAR(255) DEFAULT NULL COMMENT '手机号密文 v1.iv.ct（AES-256-GCM）'
        AFTER phone_hash,
    ADD UNIQUE KEY uk_app_user_phone_hash (phone_hash);