package com.yichen.drama.auth.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthConfigTest {

    @Test
    @DisplayName("密钥短于 32 字节不允许启动")
    void rejectShortSecret() {
        AuthProperties props = new AuthProperties();
        props.setJwtSecret("too-short");

        assertThatThrownBy(() -> new AuthConfig(props).checkSecret())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32");
    }

    @Test
    @DisplayName("32 字节及以上放行（中文按 UTF-8 字节算）")
    void acceptEnoughBytes() {
        AuthProperties props = new AuthProperties();
        props.setJwtSecret("恰好三十三个字节的密钥-abcdefghijklm");

        assertThatCode(() -> new AuthConfig(props).checkSecret()).doesNotThrowAnyException();
    }
}
