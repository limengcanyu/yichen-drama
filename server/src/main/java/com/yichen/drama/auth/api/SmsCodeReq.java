package com.yichen.drama.auth.api;

import jakarta.validation.constraints.NotBlank;

public record SmsCodeReq(@NotBlank(message = "手机号不能为空") String phone) {
}
