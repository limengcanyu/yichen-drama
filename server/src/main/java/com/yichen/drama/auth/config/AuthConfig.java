package com.yichen.drama.auth.config;

import com.yichen.drama.common.security.SecretGuards;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration
@EnableConfigurationProperties(AuthProperties.class)
public class AuthConfig {

    private static final Logger log = LoggerFactory.getLogger(AuthConfig.class);
    private static final int MIN_SECRET_BYTES = 32;

    private final AuthProperties props;
    private final Environment env;

    public AuthConfig(AuthProperties props, Environment env) {
        this.props = props;
        this.env = env;
    }

    /**
     * HS256 的全部安全性就是密钥长度，短了直接拒绝启动，别等上线才发现。
     * 另外，非 local 环境不接受仓库默认密钥——否则忘记注入 YC_JWT_SECRET 也能起来，
     * 而默认值是公开的，等于任何人可伪造令牌。
     */
    @PostConstruct
    void checkSecret() {
        SecretGuards.requireMinBytes("yichen.drama.auth.jwt-secret（YC_JWT_SECRET）",
                props.getJwtSecret(), MIN_SECRET_BYTES);
        SecretGuards.requireInjected("yichen.drama.auth.jwt-secret（YC_JWT_SECRET）",
                props.getJwtSecret(), SecretGuards.isLocal(env));
        if (props.getSms().isMock()) {
            log.warn("sms channel is MOCK: 验证码只写日志，不会真的发短信");
        }
    }
}