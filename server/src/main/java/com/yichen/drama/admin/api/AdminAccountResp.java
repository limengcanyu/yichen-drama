package com.yichen.drama.admin.api;

/** 后台账号行；不返回密码哈希。 */
public record AdminAccountResp(
        long id,
        String username,
        String displayName,
        String role,
        int status,
        Long lastLoginAt,
        Long createdAt) {
}
