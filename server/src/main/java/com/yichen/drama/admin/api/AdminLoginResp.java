package com.yichen.drama.admin.api;

import java.util.List;

/** 登录结果。capabilities 是按钮级权限清单，前端据此决定渲染哪些按钮。 */
public record AdminLoginResp(String token, long expiresAt, String displayName, String role,
                             List<String> capabilities) {
}
