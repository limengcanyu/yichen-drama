package com.yichen.drama.user.api;

import jakarta.validation.constraints.NotBlank;

/** 注销请求：验证码 + 手输确认词。 */
public record DeleteAccountReq(@NotBlank String code, @NotBlank String confirm) {
}