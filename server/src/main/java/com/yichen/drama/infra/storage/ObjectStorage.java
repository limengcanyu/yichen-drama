package com.yichen.drama.infra.storage;

import java.time.Duration;

/**
 * 对象存储访问入口。业务层只依赖本接口，不感知 S3、OSS、COS 的差异。
 * 所有方法失败时抛 StorageException，由全局异常处理归一到 50xxx 错误码。
 */
public interface ObjectStorage {

    /** 签发上传地址，contentType 参与签名，客户端 PUT 时必须带同名头。 */
    String presignPut(String key, String contentType, Duration ttl);

    /** 签发下载地址，用于播放与封面。 */
    String presignGet(String key, Duration ttl);

    boolean exists(String key);

    /** 对象字节数；对象不存在时抛 StorageException。 */
    long size(String key);

    void delete(String key);
}