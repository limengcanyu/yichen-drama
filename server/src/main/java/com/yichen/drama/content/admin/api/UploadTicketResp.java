package com.yichen.drama.content.admin.api;

/** 预签名上传地址；key 由后端生成，客户端不能自定义。 */
public record UploadTicketResp(String key, String uploadUrl, int expiresInSec) {
}