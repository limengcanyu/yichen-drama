package com.yichen.drama.admin.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AdminLoginReq(
        @NotBlank @Size(max = 32) String username,
        @NotBlank @Size(max = 64) String password) {
}
