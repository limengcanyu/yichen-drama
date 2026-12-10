package com.yichen.drama.infra.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 对象存储配置。换 OSS/COS 只改 endpoint、密钥、bucket，业务代码不动。
 * 注意：预签名 URL 与 endpoint 的 host/端口绑定，本地必须用 127.0.0.1 而不是容器名。
 */
@ConfigurationProperties(prefix = "yichen.drama.storage")
public class StorageProperties {

    private String endpoint = "http://127.0.0.1:19000";
    private String region = "us-east-1";
    private String accessKey;
    private String secretKey;
    private String bucket = "yichen-drama-media";
    private boolean pathStyle = true;
    /** 仅本地开发开启；线上不允许程序建桶。 */
    private boolean autoCreateBucket = false;

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getRegion() {
        return region;
    }

    public void setRegion(String region) {
        this.region = region;
    }

    public String getAccessKey() {
        return accessKey;
    }

    public void setAccessKey(String accessKey) {
        this.accessKey = accessKey;
    }

    public String getSecretKey() {
        return secretKey;
    }

    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
    }

    public String getBucket() {
        return bucket;
    }

    public void setBucket(String bucket) {
        this.bucket = bucket;
    }

    public boolean isPathStyle() {
        return pathStyle;
    }

    public void setPathStyle(boolean pathStyle) {
        this.pathStyle = pathStyle;
    }

    public boolean isAutoCreateBucket() {
        return autoCreateBucket;
    }

    public void setAutoCreateBucket(boolean autoCreateBucket) {
        this.autoCreateBucket = autoCreateBucket;
    }
}