package com.yichen.drama.wallet.api;

/** 金币账户：余额与累计进出，单位都是金币个数 */
public record AccountResp(long balance, long totalEarned, long totalSpent) {
}
