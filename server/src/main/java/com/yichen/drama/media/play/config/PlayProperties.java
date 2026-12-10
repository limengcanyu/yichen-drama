package com.yichen.drama.media.play.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/** 播放凭证配置。密钥只从环境变量来，本地默认值仅用于开发。 */
@ConfigurationProperties(prefix = "yichen.drama.play")
public class PlayProperties {

    private String secret = "dev-only-change-me";
    private Duration tokenTtl = Duration.ofMinutes(10);

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public Duration getTokenTtl() {
        return tokenTtl;
    }

    public void setTokenTtl(Duration tokenTtl) {
        this.tokenTtl = tokenTtl;
    }
}