package com.yichen.drama.media.playback.job;

import com.yichen.drama.media.playback.config.PlayLogProperties;
import com.yichen.drama.media.playback.domain.PlayLogPartitionRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 播放明细分区的滚动维护：每月 1 日补齐未来分区、删掉保留期之外的分区。
 * DDL 会隐式提交，所以不能包事务；单机跑，多实例要先加分布式锁。
 * 走 DDL 连接（迁移账号），业务账号没有 ALTER/DROP 权限。
 */
@Component
@ConditionalOnProperty(name = "yichen.drama.play-log.partition-job-enabled",
        havingValue = "true", matchIfMissing = true)
public class PlayLogPartitionJob {

    private static final Logger log = LoggerFactory.getLogger(PlayLogPartitionJob.class);
    private static final String TABLE = "play_log";
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final JdbcTemplate jdbc;
    private final PlayLogProperties props;

    public PlayLogPartitionJob(@Qualifier("playLogDdlJdbc") JdbcTemplate jdbc,
                              PlayLogProperties props) {
        this.jdbc = jdbc;
        this.props = props;
    }

    @Scheduled(cron = "0 20 4 1 * *", zone = "Asia/Shanghai")
    public void scheduled() {
        if (!props.isPartitionJobEnabled()) {
            return;
        }
        maintain();
    }

    public void maintain() {
        YearMonth current = YearMonth.now(ZONE);
        try {
            ensureAhead(current);
            dropExpired(current);
        } catch (RuntimeException e) {
            // 没有 DDL 权限或表被锁时不要让定时线程反复刷栈
            log.error("play_log partition maintenance failed: {}", e.getMessage());
        }
    }

    /** 缺的月份从 pmax 逐个拆出来；顺序必须升序，否则边界会倒挂 */
    private void ensureAhead(YearMonth current) {
        Set<String> existing = partitions();
        List<YearMonth> missing = PlayLogPartitionRules.missingAhead(existing,
                current, props.aheadMonths());
        if (missing.isEmpty()) {
            return;
        }
        if (!existing.contains(PlayLogPartitionRules.PMAX)) {
            log.error("{}.{} has no pmax partition, skip creating {} partitions", TABLE, TABLE,
                    missing.size());
            return;
        }
        for (YearMonth month : missing) {
            String name = PlayLogPartitionRules.name(month);
            String sql = "ALTER TABLE " + TABLE + " REORGANIZE PARTITION " + PlayLogPartitionRules.PMAX
                    + " INTO (PARTITION " + name + " VALUES LESS THAN ('"
                    + PlayLogPartitionRules.upperBound(month) + "'), PARTITION "
                    + PlayLogPartitionRules.PMAX + " VALUES LESS THAN (MAXVALUE))";
            jdbc.execute(sql);
            log.info("added partition {}.{}", TABLE, name);
        }
    }

    private void dropExpired(YearMonth current) {
        List<String> expired = PlayLogPartitionRules.expired(partitions(), current,
                props.retentionMonths());
        if (expired.isEmpty()) {
            return;
        }
        String sql = "ALTER TABLE " + TABLE + " DROP PARTITION " + String.join(", ", expired);
        jdbc.execute(sql);
        log.info("dropped expired partitions {}.{}", TABLE, expired);
    }

    private Set<String> partitions() {
        List<String> names = jdbc.queryForList("""
                SELECT PARTITION_NAME
                FROM information_schema.PARTITIONS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = ?
                  AND PARTITION_NAME IS NOT NULL
                ORDER BY PARTITION_ORDINAL_POSITION
                """, String.class, TABLE);
        return new LinkedHashSet<>(names);
    }
}