package com.yichen.drama.admin.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 超管建号：密码规则在 service 里判，这里只挡空与超长。 */
public record CreateAdminReq(
        @NotBlank @Size(max = 32) String username,
        @Size(max = 32) String displayName,
        @NotBlank String role,
        @NotBlank @Size(max = 64) String password) {
}
