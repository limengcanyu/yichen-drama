package com.yichen.drama.wallet.domain;

/** 订单状态，与 recharge_order.status 一一对应 */
public final class RechargeStatus {

    public static final int PENDING = 0;
    public static final int PAID = 1;
    public static final int CLOSED = 2;

    private RechargeStatus() {
    }
}
