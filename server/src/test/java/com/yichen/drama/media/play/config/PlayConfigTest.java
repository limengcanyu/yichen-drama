package com.yichen.drama.media.play.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlayConfigTest {

    private static PlayConfig config(PlayProperties props, String... profiles) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(profiles);
        return new PlayConfig(props, env);
    }

    @Test
    @DisplayName("local 允许仓库默认密钥，保证 clone 即跑")
    void localAcceptsDefault() {
        assertThatCode(() -> config(new PlayProperties(), "local").checkSecret())
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("非 local 用默认播放密钥拒绝启动：可自签播放地址绕过解锁")
    void rejectDefaultOutsideLocal() {
        assertThatThrownBy(() -> config(new PlayProperties(), "staging").checkSecret())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("YC_PLAY_SECRET");
    }

    @Test
    @DisplayName("非 local 注入 32 字节以上密钥放行")
    void acceptStrongOutsideLocal() {
        PlayProperties props = new PlayProperties();
        props.setSecret("9c1f7a2e5b8d0c3f6a9e2b5d8c1f4a7e");

        assertThatCode(() -> config(props, "prod").checkSecret()).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("非 local 注入但长度不足同样拒绝")
    void rejectShortOutsideLocal() {
        PlayProperties props = new PlayProperties();
        props.setSecret("short-but-custom");

        assertThatThrownBy(() -> config(props, "prod").checkSecret())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32");
    }
}