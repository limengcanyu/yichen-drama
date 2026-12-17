package com.yichen.drama.infra.storage;

import java.nio.file.Path;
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

    /**
     * 删除整个前缀下的对象（目录语义），返回删除数量。
     * 用于删剧/删集：封面、源片、HLS 切片都在一个前缀下，逐个拼 key 删不现实。
     */
    int deletePrefix(String prefix);

    /** 上传本地文件，转码 Worker 用。 */
    void put(String key, Path file, String contentType);

    /** 下载到本地文件，转码 Worker 取源片用。 */
    void download(String key, Path target);

    /** 以流方式读取对象，播放网关转发切片用；调用方负责关闭。 */
    java.io.InputStream getStream(String key);

    /**
     * 区间读：从 offset 起取 length 字节，用于播放器的 Range 请求（拖动进度条）。
     * 走对象存储的原生 range，不把整个对象拉到应用再截断。
     */
    java.io.InputStream getStream(String key, long offset, long length);
}