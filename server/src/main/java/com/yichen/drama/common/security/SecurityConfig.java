package com.yichen.drama.common.security;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

/**
 * 字段加密配置的启动校验。
 *
 * <p>两类错误必须在启动时暴露，而不是等第一条真实手机号写进来才发现：
 * 密钥长度不对（加密结果不可解）、生产环境还在用仓库里的 dev 默认密钥。
 */
@Configuration
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    private static final String DEV_HMAC_KEY = "dev-only-phone-hmac-key-change-me";
    private static final String DEV_AES_KEY = "ZGV2LW9ubHktcGhvbmUtYWVzLWtleS0zMi1ieXRlcyE=";
    private static final int MIN_HMAC_BYTES = 16;
    private static final int AES_KEY_BYTES = 32;

    private final SecurityProperties props;
    private final Environment env;

    public SecurityConfig(SecurityProperties props, Environment env) {
        this.props = props;
        this.env = env;
    }

    @PostConstruct
    void checkKeys() {
        String hmac = props.getPhoneHmacKey();
        int hmacBytes = hmac == null ? 0 : hmac.getBytes(StandardCharsets.UTF_8).length;
        if (hmacBytes < MIN_HMAC_BYTES) {
            throw new IllegalStateException(
                    "yichen.drama.security.phone-hmac-key 至少需要 " + MIN_HMAC_BYTES + " 字节，当前 " + hmacBytes);
        }

        byte[] aes = decodeAesKey(props.getPhoneAesKey());
        if (aes.length != AES_KEY_BYTES) {
            throw new IllegalStateException(
                    "yichen.drama.security.phone-aes-key 必须是 base64 编码的 " + AES_KEY_BYTES + " 字节，当前 " + aes.length);
        }

        boolean local = Arrays.asList(env.getActiveProfiles()).contains("local");
        if (!local && (DEV_HMAC_KEY.equals(hmac) || DEV_AES_KEY.equals(props.getPhoneAesKey()))) {
            throw new IllegalStateException(
                    "非 local 环境必须注入 YC_PHONE_HMAC_KEY 与 YC_PHONE_AES_KEY，不能使用仓库默认密钥");
        }
        if (props.isBackfillEnabled()) {
            log.info("phone encryption backfill enabled: 启动后将扫描并加密历史明文手机号");
        }
    }

    private static byte[] decodeAesKey(String value) {
        if (value == null || value.isBlank()) {
            return new byte[0];
        }
        try {
            return Base64.getDecoder().decode(value);
        } catch (IllegalArgumentException e) {
            return new byte[0];
        }
    }
}