package com.yichen.drama.admin.api;

import java.util.List;

/** 当前身份。capabilities 与登录响应同一份清单，刷新页面后靠它恢复按钮。 */
public record AdminMeResp(long id, String username, String displayName, String role,
                          List<String> capabilities, Long lastLoginAt) {
}
