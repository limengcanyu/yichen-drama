package com.yichen.drama.tracking.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 事件上报请求。字段刻意窄：埋点是旁路，不该有能力往库里塞任意内容。
 * name 的合法性在 Service 里按白名单二次校验（注解只挡空值与长度）。
 */
public record EventReq(
        @NotBlank(message = "事件名不能为空")
        @Size(max = 32, message = "事件名过长")
        String name,
        @Min(value = 0, message = "dramaId 不能为负")
        Long dramaId,
        @Min(value = 0, message = "collectionId 不能为负")
        Long collectionId,
        @Min(value = 0, message = "episodeNo 不能为负")
        Integer episodeNo,
        @Size(max = 32, message = "page 过长")
        String page) {
}