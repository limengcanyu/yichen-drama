package com.yichen.drama.insight.admin.api;

/** 对账差异行；typeLabel 是中文说明，省得前端再维护一份枚举。 */
public record AdminDiffResp(
        long id,
        String bizDate,
        String diffType,
        String typeLabel,
        String refKey,
        Long uid,
        String phone,
        Long expected,
        Long actual,
        String detail,
        int status,
        Long updatedAt) {
}
