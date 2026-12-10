package com.yichen.drama.common.web;

import org.slf4j.MDC;

/** 全链路追踪标识，日志模板通过 %X{traceId} 输出。 */
public final class TraceId {

    public static final String MDC_KEY = "traceId";
    public static final String HEADER = "X-Trace-Id";

    private TraceId() {
    }

    public static String current() {
        return MDC.get(MDC_KEY);
    }
}