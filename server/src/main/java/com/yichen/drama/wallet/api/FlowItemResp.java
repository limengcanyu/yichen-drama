package com.yichen.drama.wallet.api;

/** 一条金币流水；amount 正为收入、负为支出 */
public record FlowItemResp(
        long id,
        String bizType,
        long amount,
        long balanceAfter,
        String remark,
        long createdAt) {
}
