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
        checkSms();
    }

    /**
     * 短信通道的上线校验：
     * ① 非 local 不允许 Mock——登录全靠验证码，线上还在 Mock 等于没人能登进来，而且日志里会打出所有人的验证码；
     * ② 非 Mock 必须有网关地址与正文模板，缺了就是必然失败的配置，不如启动时就说清楚。
     */
    private void checkSms() {
        boolean local = SecretGuards.isLocal(env);
        AuthProperties.Sms sms = props.getSms();
        if (!local && sms.isMock()) {
            throw new IllegalStateException(
                    "非 local 环境不允许 yichen.drama.auth.sms.mock=true（YC_SMS_MOCK）："
                            + "登录依赖短信验证码，Mock 通道不会真正发送，且会把验证码写进日志");
        }
        if (!sms.isMock()) {
            if (sms.getUrl() == null || sms.getUrl().isBlank()) {
                throw new IllegalStateException(
                        "yichen.drama.auth.sms.mock=false 时必须配置 yichen.drama.auth.sms.url（YC_SMS_URL）");
            }
            if (sms.getContent() != null && !sms.getContent().isBlank() && !sms.getContent().contains("{code}")) {
                throw new IllegalStateException(
                        "yichen.drama.auth.sms.content（YC_SMS_CONTENT）必须包含占位符 {code}");
            }
        }
    }
}