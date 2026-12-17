package com.yichen.drama.wallet.api;

/**
 * 订单视图。status：0 待支付 1 已支付 2 已关闭。
 * mockPay=true 时前端可调用 /orders/{orderNo}/mock-pay 模拟支付成功（内测用）。
 * expireAt 是支付截止时间（毫秒），过期后订单会被关掉；为空表示不过期（历史数据）。
 * payParams 是渠道支付参数（P19-03，支付宝为 orderString），Mock 渠道与已支付订单为 null。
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
        Long expireAt,
        Long paidAt,
        String payParams) {
}
