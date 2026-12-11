package com.yichen.drama.admin.api;

import jakarta.validation.constraints.NotBlank;

public record UpdateAdminRoleReq(@NotBlank String role) {
}
