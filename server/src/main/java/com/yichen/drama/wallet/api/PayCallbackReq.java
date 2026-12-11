package com.yichen.drama.wallet.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 支付回调：渠道流水号 + 实付金额（分）。签名在 header X-Yc-Sign。 */
public record PayCallbackReq(
        @NotBlank String orderNo,
        @NotBlank String channelNo,
        @NotNull Long amountCents) {
}
