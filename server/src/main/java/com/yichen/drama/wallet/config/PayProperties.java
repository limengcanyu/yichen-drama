package com.yichen.drama.wallet.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 支付配置：内测只开 Mock 渠道，生产注入 YC_PAY_CALLBACK_SECRET 并关掉 Mock */
@ConfigurationProperties(prefix = "yichen.drama.pay")
public class PayProperties {

    private boolean mockEnabled = true;
    private String callbackSecret = "dev-only-pay-callback-secret";
    private String channel = "MOCK";

    public boolean isMockEnabled() {
        return mockEnabled;
    }

    public void setMockEnabled(boolean mockEnabled) {
        this.mockEnabled = mockEnabled;
    }

    public String getCallbackSecret() {
        return callbackSecret;
    }

    public void setCallbackSecret(String callbackSecret) {
        this.callbackSecret = callbackSecret;
    }

    public String getChannel() {
        return channel;
    }

    public void setChannel(String channel) {
        this.channel = channel;
    }
}
