package com.yichen.drama.tracking.api;

/** 上报结果。恒为 true——落库失败会直接抛异常，不给「收到了但没存」的中间态。 */
public record EventResp(boolean accepted) {
}