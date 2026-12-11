package com.yichen.drama.wallet.reconcile.api;

/** 对账补跑结果：扫描量与累计差异数。 */
public record ReconcileSummaryResp(String bizDate, int orders, int flows, int accounts, int diffs) {
}