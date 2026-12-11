package com.yichen.drama.admin.api;

/** 后台操作日志一行；中文标签在服务端算好，前端不再维护映射表。时间用毫秒，与其它后台接口一致。 */
public record AdminAuditLogResp(
        Long id,
        Long adminId,
        String adminName,
        String action,
        String actionLabel,
        String targetType,
        String targetLabel,
        String targetId,
        String detail,
        String ip,
        long createdAt) {
}