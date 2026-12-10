package com.yichen.drama.common.api;

import com.yichen.drama.common.web.TraceId;

/** 统一响应体，见 docs/05-接口规范.md。 */
public record Result<T>(int code, String message, T data, String traceId) {

    public static <T> Result<T> ok(T data) {
        return new Result<>(0, "ok", data, TraceId.current());
    }

    public static Result<Void> ok() {
        return ok(null);
    }

    public static <T> Result<T> fail(int code, String message) {
        return new Result<>(code, message, null, TraceId.current());
    }
}