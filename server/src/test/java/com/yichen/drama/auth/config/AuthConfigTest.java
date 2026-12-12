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

        assertThatCode(() -> config(props, "local").checkSecret()).doesNotThrowAnyException();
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
    @DisplayName("非 local 注入真实密钥、短信也已接真实通道：放行")
    void acceptInjectedOutsideLocal() {
        AuthProperties props = prodProps();
        props.getSms().setMock(false);
        props.getSms().setUrl("https://sms.example.com/send");

        assertThatCode(() -> config(props, "prod").checkSecret()).doesNotThrowAnyException();
    }

    private static AuthProperties prodProps() {
        AuthProperties props = new AuthProperties();
        props.setJwtSecret("5f2a8c1d4b6e9f0a3c7d1e8b2a5f9c4d");
        return props;
    }

    @Test
    @DisplayName("非 local 环境短信还是 Mock：拒绝启动，否则没人能登录且验证码会进日志")
    void rejectMockSmsOutsideLocal() {
        AuthProperties props = prodProps();

        assertThatThrownBy(() -> config(props, "prod").checkSecret())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("YC_SMS_MOCK");
    }

    @Test
    @DisplayName("关掉 Mock 却没配网关地址：拒绝启动")
    void rejectMissingSmsUrl() {
        AuthProperties props = prodProps();
        props.getSms().setMock(false);
        props.getSms().setUrl("");

        assertThatThrownBy(() -> config(props, "prod").checkSecret())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("YC_SMS_URL");
    }

    @Test
    @DisplayName("正文模板不含 {code}：拒绝启动，否则发出去的短信没有验证码")
    void rejectContentWithoutCode() {
        AuthProperties props = prodProps();
        props.getSms().setMock(false);
        props.getSms().setUrl("https://sms.example.com/send");
        props.getSms().setContent("请查收验证码");

        assertThatThrownBy(() -> config(props, "prod").checkSecret())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("{code}");
    }

    @Test
    @DisplayName("非 Mock + 网关地址 + 含 {code} 的正文：放行")
    void acceptRealSmsOutsideLocal() {
        AuthProperties props = prodProps();
        props.getSms().setMock(false);
        props.getSms().setUrl("https://sms.example.com/send");
        props.getSms().setContent("您的验证码是{code}");

        assertThatCode(() -> config(props, "prod").checkSecret()).doesNotThrowAnyException();
    }
}
