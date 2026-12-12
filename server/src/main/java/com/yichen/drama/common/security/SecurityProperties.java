package com.yichen.drama.common.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 字段加密与数据脱敏相关配置。
 *
 * <p>手机号是「泄露了改不回来」的那类数据（密码能重置，手机号不能），所以密钥校验比
 * JWT 更严：长度不合法直接启动失败，非本地环境仍用仓库里的 dev 默认值也直接启动失败，
 * 避免「默认密钥上了生产」这种最常见的翻车方式。
 */
@ConfigurationProperties(prefix = "yichen.drama.security")
public class SecurityProperties {

    /** HMAC-SHA256 密钥，用于生成可检索的手机号摘要。 */
    private String phoneHmacKey = "dev-only-phone-hmac-key-change-me";

    /** AES-256-GCM 密钥，base64 编码的 32 字节。 */
    private String phoneAesKey = "ZGV2LW9ubHktcGhvbmUtYWVzLWtleS0zMi1ieXRlcyE=";

    /** 启动后是否扫描并加密历史明文手机号。 */
    private boolean backfillEnabled = false;

    public String getPhoneHmacKey() {
        return phoneHmacKey;
    }

    public void setPhoneHmacKey(String phoneHmacKey) {
        this.phoneHmacKey = phoneHmacKey;
    }

    public String getPhoneAesKey() {
        return phoneAesKey;
    }

    public void setPhoneAesKey(String phoneAesKey) {
        this.phoneAesKey = phoneAesKey;
    }

    public boolean isBackfillEnabled() {
        return backfillEnabled;
    }

    public void setBackfillEnabled(boolean backfillEnabled) {
        this.backfillEnabled = backfillEnabled;
    }
}