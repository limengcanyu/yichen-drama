package com.yichen.drama.media.play.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * CDN 私有回源配置。四项（baseUrl / signSecret / originSecret / signTtl）任一缺失都不该假装能用，
 * 由 {@code PlayCdnGuard} 在启动时直接失败，而不是等用户播到一半才 403。
 */
@ConfigurationProperties(prefix = "yichen.drama.play.cdn")
public class PlayCdnProperties {

    private boolean enabled = false;
    /** 对外域名，如 https://cdn.example.com，末尾不带斜杠 */
    private String baseUrl = "";
    /** 与 CDN 侧 secure_link 共享的密钥 */
    private String signSecret = "";
    /** 回源鉴权头 X-Yc-Origin 的值 */
    private String originSecret = "";
    /** 签名有效期：太短会看到一半 403，太长等于长期有效链接 */
    private Duration signTtl = Duration.ofHours(2);

    public boolean ready() {
        return !baseUrl.isBlank() && !signSecret.isBlank() && !originSecret.isBlank()
                && signTtl != null && !signTtl.isNegative() && !signTtl.isZero();
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getSignSecret() {
        return signSecret;
    }

    public void setSignSecret(String signSecret) {
        this.signSecret = signSecret;
    }

    public String getOriginSecret() {
        return originSecret;
    }

    public void setOriginSecret(String originSecret) {
        this.originSecret = originSecret;
    }

    public Duration getSignTtl() {
        return signTtl;
    }

    public void setSignTtl(Duration signTtl) {
        this.signTtl = signTtl;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
