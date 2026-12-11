package com.yichen.drama.wallet.api;

/**
 * 订单视图。status：0 待支付 1 已支付 2 已关闭。
 * mockPay=true 时前端可调用 /orders/{orderNo}/mock-pay 模拟支付成功（内测用）。
 */
public record OrderResp(
        String orderNo,
        int packageId,
        long coins,
        long amountCents,
        String channel,
        int status,
        boolean mockPay,
        long createdAt,
        Long paidAt) {
}
