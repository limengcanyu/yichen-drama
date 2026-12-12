package com.yichen.drama.common.observe;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * 监控与告警配置。全部可在不重启的前提下理解为「保守默认」：
 * 阈值按「小样本不告警」设计，避免刚上线时几条失败就告警风暴。
 */
@ConfigurationProperties(prefix = "yichen.drama.observe")
public class ObserveProperties {

    /** 总开关：false 时告警任务空转，指标接口仍然可用。 */
    private boolean enabled = true;

    /** 指标接口的共享密钥（X-Yc-Admin-Key）；留空则接口关闭。 */
    private String adminKey = "";

    /** HTTP 统计窗口（分钟）。 */
    private int httpWindowMinutes = 10;

    /** HTTP 样本数下限：低于它就判断比率没有意义。 */
    private long httpMinSample = 50;

    /** 5xx 率阈值（0.01 = 1%）。 */
    private double httpErrorRateThreshold = 0.01;

    /** 慢请求标准（毫秒），超过计入 slow 计数。 */
    private long slowMillis = 1000;

    /** 转码统计窗口（分钟）。 */
    private int transcodeWindowMinutes = 60;

    /** 转码样本数下限。 */
    private long transcodeMinSample = 20;

    /** 转码失败率阈值（0.05 = 5%）。 */
    private double transcodeFailureRateThreshold = 0.05;

    /** 告警冷却时间：同一类告警在这段时间内只发一次。 */
    private Duration alertCooldown = Duration.ofMinutes(30);

    /** 告警推送地址（POST JSON）；留空只写日志。 */
    private String alertWebhook = "";

    /** 告警评估周期。 */
    private String alertCron = "0 */5 * * * *";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getAdminKey() {
        return adminKey;
    }

    public void setAdminKey(String adminKey) {
        this.adminKey = adminKey;
    }


    public int getHttpWindowMinutes() {
        return httpWindowMinutes;
    }

    public void setHttpWindowMinutes(int httpWindowMinutes) {
        this.httpWindowMinutes = httpWindowMinutes;
    }

    public long getHttpMinSample() {
        return httpMinSample;
    }

    public void setHttpMinSample(long httpMinSample) {
        this.httpMinSample = httpMinSample;
    }

    public double getHttpErrorRateThreshold() {
        return httpErrorRateThreshold;
    }

    public void setHttpErrorRateThreshold(double httpErrorRateThreshold) {
        this.httpErrorRateThreshold = httpErrorRateThreshold;
    }

    public long getSlowMillis() {
        return slowMillis;
    }

    public void setSlowMillis(long slowMillis) {
        this.slowMillis = slowMillis;
    }

    public int getTranscodeWindowMinutes() {
        return transcodeWindowMinutes;
    }

    public void setTranscodeWindowMinutes(int transcodeWindowMinutes) {
        this.transcodeWindowMinutes = transcodeWindowMinutes;
    }

    public long getTranscodeMinSample() {
        return transcodeMinSample;
    }

    public void setTranscodeMinSample(long transcodeMinSample) {
        this.transcodeMinSample = transcodeMinSample;
    }

    public double getTranscodeFailureRateThreshold() {
        return transcodeFailureRateThreshold;
    }

    public void setTranscodeFailureRateThreshold(double transcodeFailureRateThreshold) {
        this.transcodeFailureRateThreshold = transcodeFailureRateThreshold;
    }

    public Duration getAlertCooldown() {
        return alertCooldown;
    }

    /** .env 里留空会把 null 绑进来，留着会让冷却判断 NPE，空值一律回落默认。 */
    public void setAlertCooldown(Duration alertCooldown) {
        if (alertCooldown != null) {
            this.alertCooldown = alertCooldown;
        }
    }

    public String getAlertWebhook() {
        return alertWebhook;
    }

    public void setAlertWebhook(String alertWebhook) {
        this.alertWebhook = alertWebhook == null ? "" : alertWebhook.trim();
    }

    public String getAlertCron() {
        return alertCron;
    }

    /** 空白 cron 会让 @Scheduled 启动失败，空值一律回落默认。 */
    public void setAlertCron(String alertCron) {
        if (alertCron != null && !alertCron.isBlank()) {
            this.alertCron = alertCron;
        }
    }
}