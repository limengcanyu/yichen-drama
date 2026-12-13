package com.yichen.drama.insight.admin.api;

/** 超管查看完整手机号的响应，仅一次性返回，不缓存。 */
public record UserPhoneResp(long uid, String phone) {
}