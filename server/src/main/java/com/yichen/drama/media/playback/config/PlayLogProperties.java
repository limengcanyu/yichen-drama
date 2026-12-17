package com.yichen.drama.media.playback.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 播放明细：会话合并窗口、分区保留期与预建月数。 */
@ConfigurationProperties(prefix = "yichen.drama.play-log")
public class PlayLogProperties {

    /** 同一用户同一集多久内的上报算同一次播放会话 */
    private int sessionTtlMinutes = 30;
    /** 分区保留月数，超过的整月分区直接 drop */
    private int retentionMonths = 6;
    /** 预建未来几个月的分区 */
    private int aheadMonths = 3;
    /** 分区维护任务开关，测试里可以关掉 */
    private boolean partitionJobEnabled = true;
    /** 删分区前是否先归档到对象存储；关掉等于回到「到期直接删」 */
    private boolean archiveEnabled = true;
    /** 归档对象前缀，最终 key 为 {prefix}/pYYYYMM/{epochMillis}.ndjson.gz */
    private String archivePrefix = "archive/play_log";
    /** 单轮维护最多归档几个过期分区，剩余留到下一轮 */
    private int archiveMaxPerRun = 3;

    public boolean isArchiveEnabled() {
        return archiveEnabled;
    }

    public void setArchiveEnabled(boolean archiveEnabled) {
        this.archiveEnabled = archiveEnabled;
    }

    public String getArchivePrefix() {
        return archivePrefix;
    }

    public void setArchivePrefix(String archivePrefix) {
        this.archivePrefix = archivePrefix;
    }

    public int getArchiveMaxPerRun() {
        return archiveMaxPerRun;
    }

    public void setArchiveMaxPerRun(int archiveMaxPerRun) {
        this.archiveMaxPerRun = archiveMaxPerRun;
    }

    /** 每轮至少 1 个、最多 12 个，配错也要能跑 */
    public int archiveMaxPerRun() {
        return Math.min(Math.max(archiveMaxPerRun, 1), 12);
    }

    public String archivePrefix() {
        return archivePrefix == null || archivePrefix.isBlank() ? "archive/play_log" : archivePrefix;
    }

    public int getSessionTtlMinutes() {
        return sessionTtlMinutes;
    }

    public void setSessionTtlMinutes(int sessionTtlMinutes) {
        this.sessionTtlMinutes = sessionTtlMinutes;
    }

    public int getRetentionMonths() {
        return retentionMonths;
    }

    public void setRetentionMonths(int retentionMonths) {
        this.retentionMonths = retentionMonths;
    }

    public int getAheadMonths() {
        return aheadMonths;
    }

    public void setAheadMonths(int aheadMonths) {
        this.aheadMonths = aheadMonths;
    }

    public boolean isPartitionJobEnabled() {
        return partitionJobEnabled;
    }

    public void setPartitionJobEnabled(boolean partitionJobEnabled) {
        this.partitionJobEnabled = partitionJobEnabled;
    }

    /** 配置写错也要能跑：会话窗口 1–240 分钟，保留 1–36 个月，预建 0–12 个月 */
    public int sessionTtlMinutes() {
        return Math.min(Math.max(sessionTtlMinutes, 1), 240);
    }

    public int retentionMonths() {
        return Math.min(Math.max(retentionMonths, 1), 36);
    }

    public int aheadMonths() {
        return Math.min(Math.max(aheadMonths, 0), 12);
    }
}