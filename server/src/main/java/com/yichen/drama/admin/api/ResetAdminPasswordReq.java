package com.yichen.drama.admin.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetAdminPasswordReq(@NotBlank @Size(max = 64) String password) {
}
