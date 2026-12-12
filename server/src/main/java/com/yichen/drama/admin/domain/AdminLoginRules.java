package com.yichen.drama.admin.domain;

import java.time.Duration;

/**
 * 后台登录失败的节流口径：键名、归一化、阈值与提示文案。
 * 抽成纯函数，service 与测试共用一套规则。
 */
public final class AdminLoginRules {

    public static final String KEY_FAIL_PREFIX = "yc:v1:admin:login:fail:";
    public static final String KEY_LOCK_PREFIX = "yc:v1:admin:login:lock:";
    public static final int DEFAULT_MAX_FAIL = 5;
    public static final Duration DEFAULT_LOCK = Duration.ofMinutes(15);

    private AdminLoginRules() {
    }

    /** 用户名归一：去首尾空白 + 转小写，与后台账号判重口径一致。 */
    public static String normalize(String username) {
        if (username == null) {
            return "";
        }
        return username.trim().toLowerCase();
    }

    public static String failKey(String username) {
        return KEY_FAIL_PREFIX + normalize(username);
    }

    public static String lockKey(String username) {
        return KEY_LOCK_PREFIX + normalize(username);
    }

    /** 锁定时长的中文表述，用于 429 文案：「请 15 分钟后再试」。 */
    public static String lockHint(Duration lock) {
        long seconds = Math.max(1, lock.toSeconds());
        if (seconds % 3600 == 0) {
            return "请 " + (seconds / 3600) + " 小时后再试";
        }
        if (seconds % 60 == 0) {
            return "请 " + (seconds / 60) + " 分钟后再试";
        }
        return "请 " + seconds + " 秒后再试";
    }
}