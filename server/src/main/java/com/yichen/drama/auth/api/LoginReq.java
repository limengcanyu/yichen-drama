package com.yichen.drama.auth.api;

import jakarta.validation.constraints.NotBlank;

public record LoginReq(
        @NotBlank(message = "手机号不能为空") String phone,
        @NotBlank(message = "验证码不能为空") String code) {
}
