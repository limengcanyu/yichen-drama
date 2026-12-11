package com.yichen.drama.common.auth;

import com.yichen.drama.admin.domain.AdminRole;

/**
 * 当前请求的后台身份。与 {@link UserContext} 分开：观众身份不能进后台，后台身份也不进观众链路。
 * 由 AdminAuthFilter 写入、请求结束清理。
 */
public final class AdminContext {

    public record Principal(long id, String username, String displayName, AdminRole role) {
    }

    private static final ThreadLocal<Principal> PRINCIPAL = new ThreadLocal<>();

    private AdminContext() {
    }

    public static void set(Principal principal) {
        PRINCIPAL.set(principal);
    }

    public static Principal principal() {
        return PRINCIPAL.get();
    }

    public static Principal require() {
        Principal principal = PRINCIPAL.get();
        if (principal == null) {
            throw new com.yichen.drama.common.error.BizException(
                    com.yichen.drama.common.error.ErrorCode.UNAUTHORIZED);
        }
        return principal;
    }

    public static boolean isSuperAdmin() {
        Principal principal = PRINCIPAL.get();
        return principal != null && principal.role() == AdminRole.SUPER_ADMIN;
    }

    public static void clear() {
        PRINCIPAL.remove();
    }
}