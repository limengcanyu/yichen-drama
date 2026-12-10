package com.yichen.drama.infra.storage;

/** 对象存储访问失败，统一转成 50002 播放地址失败或 50003 上传失败。 */
public class StorageException extends RuntimeException {

    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }

    public StorageException(String message) {
        super(message);
    }
}