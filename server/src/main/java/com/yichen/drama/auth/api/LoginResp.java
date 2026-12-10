package com.yichen.drama.auth.api;

import com.yichen.drama.user.api.UserResp;

public record LoginResp(String accessToken, String refreshToken, long expiresIn, UserResp user) {
}
