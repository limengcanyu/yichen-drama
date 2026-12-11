package com.yichen.drama.wallet.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 对账配置：yichen.drama.reconcile.* */
@ConfigurationProperties(prefix = "yichen.drama.reconcile")
public class ReconcileProperties {

    /** 关掉定时任务，测试与本地需要时用手工补跑接口 */
    private boolean enabled = true;
    /** 每天跑昨天 */
    private String cron = "0 10 3 * * *";
    /** 补跑接口的共享密钥；留空则接口关闭 */
    private String adminKey = "";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getCron() {
        return cron;
    }

    public void setCron(String cron) {
        this.cron = cron;
    }

    public String getAdminKey() {
        return adminKey;
    }

    public void setAdminKey(String adminKey) {
        this.adminKey = adminKey;
    }
}