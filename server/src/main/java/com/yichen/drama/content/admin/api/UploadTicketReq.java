package com.yichen.drama.content.admin.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 取上传凭证：contentType 参与签名，客户端 PUT 时必须带同名头。 */
public record UploadTicketReq(
        @NotBlank(message = "contentType 不能为空") @Size(max = 100) String contentType,
        @NotBlank(message = "扩展名不能为空")
        @Pattern(regexp = "[a-zA-Z0-9]{1,5}", message = "扩展名只允许字母数字") String ext) {
}