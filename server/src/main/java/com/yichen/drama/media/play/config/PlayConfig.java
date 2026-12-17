package com.yichen.drama.media.play.config;

import com.yichen.drama.common.security.SecretGuards;
import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration
@EnableConfigurationProperties({PlayProperties.class, PlayCdnProperties.class})
public class PlayConfig {

    /** HMAC-SHA256 的密钥长度：低于 32 字节在非 local 环境直接拒绝。 */
    private static final int MIN_SECRET_BYTES = 32;

    private final PlayProperties props;
    private final Environment env;

    public PlayConfig(PlayProperties props, Environment env) {
        this.props = props;
        this.env = env;
    }

    /**
     * 播放凭证密钥能自签播放地址，等于绕过解锁与防盗链。
     * 仓库默认值 "dev-only-change-me" 是公开的，非 local 必须换掉。
     */
    @PostConstruct
    void checkSecret() {
        SecretGuards.requireStrong("yichen.drama.play.secret（YC_PLAY_SECRET）",
                props.getSecret(), SecretGuards.isLocal(env), MIN_SECRET_BYTES);
    }
}