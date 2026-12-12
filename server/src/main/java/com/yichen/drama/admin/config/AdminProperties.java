package com.yichen.drama.admin.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/** 后台配置：yichen.drama.admin.* */
@ConfigurationProperties(prefix = "yichen.drama.admin")
public class AdminProperties {

    /** 首个超管：仅当 admin_user 为空时创建 */
    private String bootstrapUsername = "admin";
    private String bootstrapPassword = "";
    private String bootstrapDisplayName = "易宸超管";
    /** 后台令牌有效期，低频操作不做 refresh */
    private Duration tokenTtl = Duration.ofHours(8);
    /** 连续登录失败达到该次数即锁定 */
    private int loginMaxFail = 5;
    /** 锁定时长，同时是失败计数的滑动窗口 */
    private Duration loginLock = Duration.ofMinutes(15);

    public String getBootstrapUsername() {
        return bootstrapUsername;
    }

    public void setBootstrapUsername(String bootstrapUsername) {
        this.bootstrapUsername = bootstrapUsername;
    }

    public String getBootstrapPassword() {
        return bootstrapPassword;
    }

    public void setBootstrapPassword(String bootstrapPassword) {
        this.bootstrapPassword = bootstrapPassword;
    }

    public String getBootstrapDisplayName() {
        return bootstrapDisplayName;
    }

    public void setBootstrapDisplayName(String bootstrapDisplayName) {
        this.bootstrapDisplayName = bootstrapDisplayName;
    }

    public Duration getTokenTtl() {
        return tokenTtl;
    }

    public void setTokenTtl(Duration tokenTtl) {
        this.tokenTtl = tokenTtl;
    }

    public int getLoginMaxFail() {
        return loginMaxFail;
    }

    public void setLoginMaxFail(int loginMaxFail) {
        this.loginMaxFail = loginMaxFail;
    }

    public Duration getLoginLock() {
        return loginLock;
    }

    public void setLoginLock(Duration loginLock) {
        this.loginLock = loginLock;
    }
}
