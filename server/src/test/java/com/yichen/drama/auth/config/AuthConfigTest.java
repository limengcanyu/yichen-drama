package com.yichen.drama.auth.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthConfigTest {

    private static AuthConfig config(AuthProperties props, String... profiles) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(profiles);
        return new AuthConfig(props, env);
    }

    @Test
    @DisplayName("密钥短于 32 字节不允许启动")
    void rejectShortSecret() {
        AuthProperties props = new AuthProperties();
        props.setJwtSecret("too-short");

        assertThatThrownBy(() -> config(props).checkSecret())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32");
    }

    @Test
    @DisplayName("32 字节及以上放行（中文按 UTF-8 字节算）")
    void acceptEnoughBytes() {
        AuthProperties props = new AuthProperties();
        props.setJwtSecret("恰好三十三个字节的密钥-abcdefghijklm");

        assertThatCode(() -> config(props).checkSecret()).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("非 local 环境用仓库默认 JWT 密钥拒绝启动：默认值是公开的")
    void rejectDefaultSecretOutsideLocal() {
        AuthProperties props = new AuthProperties();

        assertThatThrownBy(() -> config(props, "staging").checkSecret())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("YC_JWT_SECRET");
    }

    @Test
    @DisplayName("非 local 注入真实密钥放行")
    void acceptInjectedOutsideLocal() {
        AuthProperties props = new AuthProperties();
        props.setJwtSecret("5f2a8c1d4b6e9f0a3c7d1e8b2a5f9c4d");

        assertThatCode(() -> config(props, "prod").checkSecret()).doesNotThrowAnyException();
    }
}