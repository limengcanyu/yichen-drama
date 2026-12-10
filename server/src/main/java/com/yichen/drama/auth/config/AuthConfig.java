package com.yichen.drama.auth.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.nio.charset.StandardCharsets;
import jakarta.annotation.PostConstruct;

@Configuration
@EnableConfigurationProperties(AuthProperties.class)
public class AuthConfig {

    private static final Logger log = LoggerFactory.getLogger(AuthConfig.class);
    private static final int MIN_SECRET_BYTES = 32;

    private final AuthProperties props;

    public AuthConfig(AuthProperties props) {
        this.props = props;
    }

    /** HS256 的全部安全性就是密钥长度，短了直接拒绝启动，别等上线才发现。 */
    @PostConstruct
    void checkSecret() {
        int bytes = props.getJwtSecret() == null ? 0
                : props.getJwtSecret().getBytes(StandardCharsets.UTF_8).length;
        if (bytes < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "yichen.drama.auth.jwt-secret 至少需要 " + MIN_SECRET_BYTES + " 字节，当前 " + bytes);
        }
        if (props.getSms().isMock()) {
            log.warn("sms channel is MOCK: 验证码只写日志，不会真的发短信");
        }
    }
}
