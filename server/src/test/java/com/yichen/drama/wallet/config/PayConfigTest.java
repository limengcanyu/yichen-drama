package com.yichen.drama.wallet.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PayConfigTest {

    private static PayConfig config(PayProperties props, String... profiles) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(profiles);
        return new PayConfig(props, env);
    }

    @Test
    @DisplayName("local 允许默认密钥 + Mock 渠道")
    void localAllowsMockAndDefault() {
        assertThatCode(() -> config(new PayProperties(), "local").checkPaySettings())
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("非 local 必须关掉 Mock 支付：它跳过验签直接置成功")
    void rejectMockOutsideLocal() {
        PayProperties props = new PayProperties();
        props.setCallbackSecret("9c1f7a2e5b8d0c3f6a9e2b5d8c1f4a7e");
        props.setMockEnabled(true);

        assertThatThrownBy(() -> config(props, "prod").checkPaySettings())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mock-enabled");
    }

    @Test
    @DisplayName("非 local 用默认回调密钥拒绝启动：可伪造支付成功")
    void rejectDefaultSecretOutsideLocal() {
        PayProperties props = new PayProperties();
        props.setMockEnabled(false);

        assertThatThrownBy(() -> config(props, "staging").checkPaySettings())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("YC_PAY_CALLBACK_SECRET");
    }

    @Test
    @DisplayName("非 local 关 Mock 且注入强密钥放行")
    void acceptReadyOutsideLocal() {
        PayProperties props = new PayProperties();
        props.setMockEnabled(false);
        props.setCallbackSecret("9c1f7a2e5b8d0c3f6a9e2b5d8c1f4a7e");

        assertThatCode(() -> config(props, "prod").checkPaySettings()).doesNotThrowAnyException();
    }
}