package com.yichen.drama.wallet.reconcile.domain;

/** 对账差异类型。枚举值进库，只增不改（docs/05 兼容性约定）。 */
public enum ReconcileType {

    /** 订单已支付，但没有对应的充值流水：少币 */
    ORDER_WITHOUT_COIN("订单已支付但未发币"),
    /** 有充值流水，却没有已支付订单：多币或状态不一致 */
    COIN_WITHOUT_ORDER("充值流水找不到已支付订单"),
    /** 订单与流水都在，但金币数不一致 */
    AMOUNT_MISMATCH("订单金币与流水金额不一致"),
    /** 账户余额与流水加总不一致 */
    BALANCE_MISMATCH("账户余额与流水合计不一致");

    private final String label;

    ReconcileType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}