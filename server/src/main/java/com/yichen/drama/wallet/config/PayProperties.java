package com.yichen.drama.wallet.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 支付配置：内测只开 Mock 渠道，生产注入 YC_PAY_CALLBACK_SECRET 并关掉 Mock */
@ConfigurationProperties(prefix = "yichen.drama.pay")
public class PayProperties {

    private boolean mockEnabled = true;
    private String callbackSecret = "dev-only-pay-callback-secret";
    private String channel = "MOCK";
    /** 待支付订单有效期（分钟），夹取 1–1440 */
    private int orderTtlMinutes = 15;
    /** 过期关单任务开关，测试里可以关掉避免干扰 */
    private boolean expireJobEnabled = true;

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

    public int getOrderTtlMinutes() {
        return orderTtlMinutes;
    }

    public void setOrderTtlMinutes(int orderTtlMinutes) {
        this.orderTtlMinutes = orderTtlMinutes;
    }

    public boolean isExpireJobEnabled() {
        return expireJobEnabled;
    }

    public void setExpireJobEnabled(boolean expireJobEnabled) {
        this.expireJobEnabled = expireJobEnabled;
    }

    /** 配置写错也不该让订单永久挂着：越界夹回默认 15 分钟 */
    public int ttlMinutes() {
        if (orderTtlMinutes < 1) return 15;
        return Math.min(orderTtlMinutes, 1440);
    }
}
