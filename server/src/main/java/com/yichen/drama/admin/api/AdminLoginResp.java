package com.yichen.drama.admin.api;

public record AdminLoginResp(String token, long expiresAt, String displayName, String role) {
}
