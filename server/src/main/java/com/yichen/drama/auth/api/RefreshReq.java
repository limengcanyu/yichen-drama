package com.yichen.drama.auth.api;

import jakarta.validation.constraints.NotBlank;

public record RefreshReq(@NotBlank(message = "refreshToken 不能为空") String refreshToken) {
}
