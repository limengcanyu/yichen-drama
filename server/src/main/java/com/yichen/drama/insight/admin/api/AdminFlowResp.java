package com.yichen.drama.insight.admin.api;

/** 后台金币流水行；amount 正为收入、负为支出。 */
public record AdminFlowResp(
        long id,
        long uid,
        String phone,
        String bizType,
        String bizId,
        long amount,
        long balanceAfter,
        String remark,
        long createdAt) {
}
