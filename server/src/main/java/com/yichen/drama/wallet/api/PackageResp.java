package com.yichen.drama.wallet.api;

/** 充值套餐；金额单位分，金币单位个 */
public record PackageResp(int id, long coins, long amountCents, String label) {
}
