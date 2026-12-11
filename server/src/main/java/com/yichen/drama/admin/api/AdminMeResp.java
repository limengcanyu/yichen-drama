package com.yichen.drama.admin.api;

public record AdminMeResp(long id, String username, String displayName, String role, Long lastLoginAt) {
}
