package com.yichen.drama.media.domain;

/** 转码任务状态。数据库存 tinyint，业务代码只认枚举。 */
public enum TranscodeStatus {

    PENDING(0),
    RUNNING(1),
    SUCCESS(2),
    FAILED(3);

    private final int code;

    TranscodeStatus(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    public static TranscodeStatus of(int code) {
        for (TranscodeStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        throw new IllegalArgumentException("unknown transcode status: " + code);
    }

    /** 只允许 PENDING→RUNNING、RUNNING→SUCCESS/FAILED、RUNNING→PENDING（重试）。 */
    public boolean canTransitTo(TranscodeStatus target) {
        return switch (this) {
            case PENDING -> target == RUNNING;
            case RUNNING -> target == SUCCESS || target == FAILED || target == PENDING;
            case SUCCESS, FAILED -> false;
        };
    }
}