package com.yichen.drama.content.admin.api;

import jakarta.validation.constraints.NotBlank;

/** 确认对象已上传；key 必须原样带回上传凭证里返回的值。 */
public record UploadedReq(@NotBlank(message = "对象 key 不能为空") String key) {
}