package com.yichen.drama.common.auth;

/**
 * 当前请求的用户身份。只在请求线程内有效，由 JwtAuthFilter 写入、请求结束时清理，
 * 业务代码不得跨线程读取（异步任务里请显式传 uid）。
 */
public final class UserContext {

    private static final ThreadLocal<Long> UID = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(long uid) {
        UID.set(uid);
    }

    public static Long uid() {
        return UID.get();
    }

    public static long requireUid() {
        Long uid = UID.get();
        if (uid == null) {
            throw new com.yichen.drama.common.error.BizException(
                    com.yichen.drama.common.error.ErrorCode.UNAUTHORIZED);
        }
        return uid;
    }

    public static void clear() {
        UID.remove();
    }
}
