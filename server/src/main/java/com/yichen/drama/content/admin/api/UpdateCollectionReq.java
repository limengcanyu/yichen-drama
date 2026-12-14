package com.yichen.drama.content.admin.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 改专题基本信息；coverDramaId 传 null 表示回到「取排第一的成员」。 */
public record UpdateCollectionReq(
        @NotBlank(message = "专题名不能为空") @Size(max = 32, message = "专题名最长 32 字") String name,
        @Size(max = 120, message = "一句话文案最长 120 字") String summary,
        Long coverDramaId) {
}