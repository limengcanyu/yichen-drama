package com.yichen.drama.system.api;

/** 系统信息响应：供端上校验版本与运维探活，不含任何业务数据。 */
public record SystemInfoResp(
        String application,
        String version,
        String profile,
        long serverTime,
        String javaVersion
) {
}