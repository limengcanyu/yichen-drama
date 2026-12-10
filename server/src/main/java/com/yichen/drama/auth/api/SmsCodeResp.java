package com.yichen.drama.auth.api;

/** debugCode 只在本地联调时返回，生产为 null。 */
public record SmsCodeResp(long expireIn, String debugCode) {
}
