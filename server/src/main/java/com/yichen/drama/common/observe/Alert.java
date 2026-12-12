package com.yichen.drama.common.observe;

/**
 * 一条告警。code 用于冷却去重，message 直接进日志/推送。
 */
public record Alert(String code, String level, String message) {

    public static final String LEVEL_WARN = "WARN";
    public static final String LEVEL_CRITICAL = "CRITICAL";

    public static Alert of(String code, String level, String message) {
        return new Alert(code, level, message);
    }
}