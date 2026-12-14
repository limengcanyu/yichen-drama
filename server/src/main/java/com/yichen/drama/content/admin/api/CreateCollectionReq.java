package com.yichen.drama.content.admin.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 建专题。建出来是草稿态，选好剧再上架。 */
public record CreateCollectionReq(
        @NotBlank(message = "专题名不能为空") @Size(max = 32, message = "专题名最长 32 字") String name,
        @Size(max = 120, message = "一句话文案最长 120 字") String summary) {
}