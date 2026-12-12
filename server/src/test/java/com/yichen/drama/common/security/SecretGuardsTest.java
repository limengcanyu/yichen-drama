package com.yichen.drama.common.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecretGuardsTest {

    private static MockEnvironment env(String... profiles) {
        MockEnvironment e = new MockEnvironment();
        e.setActiveProfiles(profiles);
        return e;
    }

    @Test
    @DisplayName("local 认仓库默认值：clone 下来就能跑")
    void localAcceptsDevDefaults() {
        assertThat(SecretGuards.isLocal(env("local"))).isTrue();
        assertThatCode(() -> SecretGuards.requireInjected("k", "dev-only-change-me", true))
                .doesNotThrowAnyException();
        assertThatCode(() -> SecretGuards.requireStrong("k", "dev-only-change-me", true, 32))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("非 local 拒绝仓库默认值与常见占位词，报错里带配置名")
    void prodRejectsDevDefault() {
        assertThatThrownBy(() -> SecretGuards.requireInjected(
                "yichen.drama.play.secret（YC_PLAY_SECRET）", "dev-only-change-me", false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("YC_PLAY_SECRET")
                .hasMessageContaining("占位值");

        // .env.example 里的 change-me 占位值长度够、看着像真密钥，同样要拦
        assertThatThrownBy(() -> SecretGuards.requireInjected(
                "yichen.drama.auth.jwt-secret（YC_JWT_SECRET）",
                "change-me-in-real-env-please-32bytes-min", false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("YC_JWT_SECRET");
    }

    @Test
    @DisplayName("空值与空白一律拒绝，本地也不例外")
    void blankRejectedEverywhere() {
        assertThatThrownBy(() -> SecretGuards.requireInjected("k", null, true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("未配置");
        assertThatThrownBy(() -> SecretGuards.requireInjected("k", "   ", true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("未配置");
    }

    @Test
    @DisplayName("非 local 还要求长度下限，短密钥即使不是默认值也拒绝")
    void prodRejectsShortSecret() {
        assertThatThrownBy(() -> SecretGuards.requireStrong("k", "a-real-but-short-secret", false, 32))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32");
    }

    @Test
    @DisplayName("非 local 且注入合格：放行")
    void prodAcceptsInjected() {
        String ok = "5f2a8c1d4b6e9f0a3c7d1e8b2a5f9c4d";
        assertThatCode(() -> SecretGuards.requireStrong("k", ok, false, 32)).doesNotThrowAnyException();
        assertThatCode(() -> SecretGuards.requireInjected("k", ok, false)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("长度按 UTF-8 字节算，中文密钥不会被误判")
    void lengthUsesUtf8Bytes() {
        String chinese = "恰好三十三个字节的密钥-abcdefghijklm";
        assertThatCode(() -> SecretGuards.requireMinBytes("k", chinese, 32)).doesNotThrowAnyException();
    }
}