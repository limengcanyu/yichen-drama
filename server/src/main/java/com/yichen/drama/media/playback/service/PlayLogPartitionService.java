package com.yichen.drama.media.playback.service;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.media.playback.config.PlayLogProperties;
import com.yichen.drama.media.playback.domain.PlayLogPartitionRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * play_log 分区状态与维护。
 *
 * <p>分两件事：{@link #status()} 只读（业务数据源就够，任何账号都能查 information_schema），
 * {@link #maintain()} 是 DDL（必须走迁移账号的专用连接）。拆开是为了让「看状态」永远可用——
 * 恰恰在 DDL 出问题的时候，最需要能看见状态。
 *
 * <p>维护本身幂等：缺的补、到期的删。失败不做重试，交给下一次调度，
 * 因为 DDL 失败通常是权限或锁，原地重试只会更糟。
 */
@Service
public class PlayLogPartitionService {

    private static final Logger log = LoggerFactory.getLogger(PlayLogPartitionService.class);
    private static final String TABLE = "play_log";
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final JdbcTemplate jdbc;
    private final ObjectProvider<JdbcTemplate> ddlJdbc;
    private final PlayLogProperties props;
    private final PlayLogArchiveService archiveService;

    public PlayLogPartitionService(JdbcTemplate jdbc,
                                   @Qualifier("playLogDdlJdbc") ObjectProvider<JdbcTemplate> ddlJdbc,
                                   PlayLogProperties props,
                                   PlayLogArchiveService archiveService) {
        this.jdbc = jdbc;
        this.ddlJdbc = ddlJdbc;
        this.props = props;
        this.archiveService = archiveService;
    }

    /** 分区现状 + 健康判定，不触发任何 DDL。 */
    public Snapshot status() {
        Set<String> existing = partitions();
        // 存在性探活而不是 COUNT：pmax 里数据最多的时候，COUNT 会全扫兜底分区
        boolean pmaxHasData = Boolean.TRUE.equals(jdbc.query(
                "SELECT EXISTS(SELECT 1 FROM " + TABLE + " PARTITION (" + PlayLogPartitionRules.PMAX + ") LIMIT 1)",
                rs -> rs.next() && rs.getBoolean(1)));
        PlayLogPartitionRules.Health health = PlayLogPartitionRules.health(
                existing, YearMonth.now(ZONE), props.aheadMonths(), pmaxHasData);
        List<String> missingNames = health.missing().stream()
                .map(PlayLogPartitionRules::name)
                .toList();
        return new Snapshot(new ArrayList<>(existing), missingNames, health.pmaxPresent(),
                health.pmaxHasData(), props.aheadMonths(), props.retentionMonths(),
                health.healthy(), Instant.now().toEpochMilli());
    }

    /** 补缺分区 + 删过期分区；结束后复查一遍，仍然不健康就记 error。 */
    public Snapshot maintain() {
        JdbcTemplate ddl = ddlJdbc.getIfAvailable();
        if (ddl == null) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "分区维护连接不可用（已关闭 DDL 任务）");
        }
        YearMonth current = YearMonth.now(ZONE);
        try {
            ensureAhead(ddl, current);
            dropExpired(ddl, current);
        } catch (RuntimeException e) {
            log.error("play_log partition maintenance failed: {}", e.getMessage());
            throw new BizException(ErrorCode.SYSTEM_ERROR, "分区维护失败：" + e.getMessage());
        }
        Snapshot snapshot = status();
        warnIfUnhealthy(snapshot);
        return snapshot;
    }

    /** 缺的月份从 pmax 逐个拆出来；顺序必须升序，否则边界会倒挂 */
    private void ensureAhead(JdbcTemplate ddl, YearMonth current) {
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
            ddl.execute(sql);
            log.info("added partition {}.{}", TABLE, name);
        }
    }

    /**
     * 删过期分区，前提是每个月都先归档成功（P19-02）。归档失败的分区留下、记 error，
     * 下一轮再试；单轮最多处理 archiveMaxPerRun 个，避免一次维护跑太久。
     */
    private void dropExpired(JdbcTemplate ddl, YearMonth current) {
        List<String> expired = PlayLogPartitionRules.expired(partitions(), current,
                props.retentionMonths());
        if (expired.isEmpty()) {
            return;
        }
        int budget = props.archiveMaxPerRun();
        int attempts = 0;
        List<String> droppable = new ArrayList<>();
        for (String name : expired) {
            if (attempts >= budget) {
                log.info("archive budget {} used, {} expired partitions left for next run",
                        budget, expired.size() - attempts);
                break;
            }
            attempts++;
            YearMonth month = PlayLogPartitionRules.parse(name);
            if (month == null) {
                droppable.add(name);
                continue;
            }
            PlayLogArchiveService.ArchiveOutcome outcome = archiveService.archive(month);
            if (outcome.removable()) {
                droppable.add(name);
            } else {
                log.error("skip dropping {} because archive failed: {}", name, outcome.note());
            }
        }
        if (droppable.isEmpty()) {
            return;
        }
        ddl.execute("ALTER TABLE " + TABLE + " DROP PARTITION " + String.join(", ", droppable));
        log.info("dropped expired partitions {}.{}", TABLE, droppable);
    }

    /** 不健康就记 error：运维靠日志搜索能发现，后台页面能直接看见。 */
    public void warnIfUnhealthy(Snapshot snapshot) {
        if (snapshot.healthy()) {
            return;
        }
        if (!snapshot.pmaxPresent()) {
            log.error("play_log partition unhealthy: pmax missing, structure needs manual fix");
        }
        if (snapshot.pmaxHasData()) {
            log.error("play_log partition unhealthy: rows are falling into pmax, data leaked");
        }
        if (!snapshot.missing().isEmpty()) {
            log.error("play_log partition unhealthy: missing partitions {}", snapshot.missing());
        }
    }

    public Set<String> partitions() {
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

    public record Snapshot(List<String> existing, List<String> missing, boolean pmaxPresent,
                           boolean pmaxHasData, int aheadMonths, int retentionMonths,
                           boolean healthy, long checkedAt) {
    }
}