package com.yichen.drama.media.domain;

/** 失败后的去留判断：次数没用完就回队列，用完就终结。 */
public final class RetryPolicy {

    private RetryPolicy() {
    }

    /**
     * @param currentRetry 本次失败前的重试次数
     * @param maxRetry     允许的最大重试次数（不含首次执行）
     * @return 失败后应落入的状态
     */
    public static TranscodeStatus afterFailure(int currentRetry, int maxRetry) {
        if (maxRetry < 0) {
            throw new IllegalArgumentException("maxRetry must not be negative");
        }
        return currentRetry + 1 < maxRetry ? TranscodeStatus.PENDING : TranscodeStatus.FAILED;
    }
}