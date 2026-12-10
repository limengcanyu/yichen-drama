package com.yichen.drama.infra.ffmpeg;

/** FFmpeg 执行失败（非 0 退出、超时、二进制缺失），携带截断后的错误输出。 */
public class FfmpegException extends RuntimeException {

    public FfmpegException(String message) {
        super(message);
    }

    public FfmpegException(String message, Throwable cause) {
        super(message, cause);
    }
}