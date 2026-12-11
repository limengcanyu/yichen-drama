package com.yichen.drama.wallet.api;

import jakarta.validation.constraints.NotNull;

public record CreateOrderReq(@NotNull Integer packageId) {
}
