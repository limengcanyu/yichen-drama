package com.yichen.drama.common.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 接口限流配置。默认值按「读多写少」定：读 300/分、写 60/分、敏感 20/分。
 * 本地与集成测试需要放大阈值（所有请求都来自 127.0.0.1，共享一个 IP）。
 */
@ConfigurationProperties(prefix = "yichen.drama.rate-limit")
public class RateLimitProperties {

    /** 关掉就完全放行，用于本地压测。生产不要关。 */
    private boolean enabled = true;
    private int defaultPerMinute = 300;
    private int writePerMinute = 60;
    private int sensitivePerMinute = 20;
    /** 部署在反向代理后面时置 true，按 X-Forwarded-For 首段取真实 IP */
    private boolean trustProxy = false;

    public int permitOf(RateLimitRules.Bucket bucket) {
        return switch (bucket) {
            case WRITE -> writePerMinute;
            case SENSITIVE -> sensitivePerMinute;
            case READ -> defaultPerMinute;
        };
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getDefaultPerMinute() {
        return defaultPerMinute;
    }

    public void setDefaultPerMinute(int defaultPerMinute) {
        this.defaultPerMinute = defaultPerMinute;
    }

    public int getWritePerMinute() {
        return writePerMinute;
    }

    public void setWritePerMinute(int writePerMinute) {
        this.writePerMinute = writePerMinute;
    }

    public int getSensitivePerMinute() {
        return sensitivePerMinute;
    }

    public void setSensitivePerMinute(int sensitivePerMinute) {
        this.sensitivePerMinute = sensitivePerMinute;
    }

    public boolean isTrustProxy() {
        return trustProxy;
    }

    public void setTrustProxy(boolean trustProxy) {
        this.trustProxy = trustProxy;
    }
}