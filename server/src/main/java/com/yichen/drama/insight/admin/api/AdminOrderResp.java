package com.yichen.drama.insight.admin.api;

/** 后台订单行；手机号只给脱敏值。 */
public record AdminOrderResp(
        long id,
        String orderNo,
        long uid,
        String phone,
        Integer packageId,
        long coins,
        long amountCents,
        String channel,
        String channelNo,
        int status,
        long createdAt,
        Long paidAt) {
}
