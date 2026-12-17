package com.yichen.drama.media.playback.service;

import com.yichen.drama.infra.storage.ObjectStorage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P19-02 过期分区归档，打本地真 MySQL + 真 RustFS（默认不跑）：
 * ./mvnw test -Dyc.it.db=true -Dyc.it.storage=true -Dtest=PlayLogArchiveIntegrationTest
 *
 * <p>为了造出「过期分区」，测试会把最早的一个月分区 REORGANIZE 出 2024-01，
 * 跑完再把 p202401 删掉恢复原样——真实库上做 DDL，所以只在本地联调时跑。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@EnabledIfSystemProperty(named = "yc.it.storage", matches = "true")
@DisplayName("P19-02 过期分区归档")
class PlayLogArchiveIntegrationTest {

    private static final YearMonth OLD = YearMonth.of(2024, 1);
    private static final String OLD_PARTITION = "p202401";
    private static final String MONTH_LABEL = "2024-01";

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    @Qualifier("playLogDdlJdbc")
    private JdbcTemplate ddl;
    @Autowired
    private PlayLogPartitionService partitionService;
    @Autowired
    private PlayLogArchiveService archiveService;
    @Autowired
    private ObjectStorage storage;

    @BeforeEach
    void prepare() {
        ensureOldPartition();
        jdbc.update("DELETE FROM play_log WHERE started_at >= ? AND started_at < ?",
                OLD.atDay(1).atStartOfDay(), OLD.plusMonths(1).atDay(1).atStartOfDay());
        insertRow(1, true);
        insertRow(2, false);
        jdbc.update("DELETE FROM play_log_archive WHERE archive_month = ?", MONTH_LABEL);
    }

    @AfterEach
    void cleanup() {
        List<String> keys = jdbc.queryForList(
                "SELECT object_key FROM play_log_archive WHERE archive_month = ?",
                String.class, MONTH_LABEL);
        keys.stream().filter(k -> k != null && !k.isBlank()).forEach(storage::delete);
        jdbc.update("DELETE FROM play_log_archive WHERE archive_month = ?", MONTH_LABEL);
        if (partitionExists(OLD_PARTITION)) {
            ddl.execute("ALTER TABLE play_log DROP PARTITION " + OLD_PARTITION);
        }
    }

    @Test
    @DisplayName("维护：先归档再删分区，台账行数与校验和对得上，对象可解压")
    void maintain_shouldArchiveThenDrop() throws Exception {
        var snapshot = partitionService.maintain();

        assertThat(snapshot.existing()).doesNotContain(OLD_PARTITION);

        Map<String, Object> ledger = jdbc.queryForMap("""
                SELECT object_key, row_count, byte_size, sha256, status, fail_reason
                FROM play_log_archive WHERE archive_month = ? AND status = 'SUCCEEDED'
                """, MONTH_LABEL);
        assertThat(((Number) ledger.get("row_count")).longValue()).isEqualTo(2);
        assertThat((String) ledger.get("fail_reason")).isEmpty();
        assertThat((String) ledger.get("sha256")).hasSize(64);

        String key = (String) ledger.get("object_key");
        assertThat(key).startsWith("archive/play_log/p202401/").endsWith(".ndjson.gz");
        assertThat(storage.exists(key)).isTrue();
        assertThat(storage.size(key)).isEqualTo(((Number) ledger.get("byte_size")).longValue());

        String content = unzip(storage.getStream(key));
        String[] lines = content.split("\n");
        assertThat(lines).hasSize(2);
        assertThat(lines[0]).contains("\"uid\":900000001").contains("\"finished\":true");
        assertThat(lines[1]).contains("\"finished\":false").contains("\"startedAt\":\"2024-01-05T10:0");
    }

    @Test
    @DisplayName("幂等：已有成功台账时直接删，不再产生新对象")
    void maintain_shouldSkipWhenAlreadyArchived() {
        String key = "archive/play_log/p202401/used-by-test.ndjson.gz";
        jdbc.update("""
                INSERT INTO play_log_archive
                    (archive_month, partition_name, object_key, row_count, byte_size, sha256, status)
                VALUES (?, ?, ?, 2, 100, ?, 'SUCCEEDED')
                """, MONTH_LABEL, OLD_PARTITION, key, "a".repeat(64));

        var snapshot = partitionService.maintain();
        assertThat(snapshot.existing()).doesNotContain(OLD_PARTITION);

        Long total = jdbc.queryForObject(
                "SELECT COUNT(*) FROM play_log_archive WHERE archive_month = ?", Long.class,
                MONTH_LABEL);
        assertThat(total).isEqualTo(1);
        assertThat(storage.exists(key)).isFalse();
    }

    @Test
    @DisplayName("最近归档列表按时间倒序，含行数与状态")
    void recent_shouldListLedger() {
        partitionService.maintain();

        var rows = archiveService.recent(10);
        assertThat(rows).isNotEmpty();
        var latest = rows.get(0);
        assertThat(latest.month()).isEqualTo(MONTH_LABEL);
        assertThat(latest.status()).isEqualTo("SUCCEEDED");
        assertThat(latest.rowCount()).isEqualTo(2);
        assertThat(latest.createdAt()).isPositive();
    }

    private void insertRow(int seq, boolean finished) {
        jdbc.update("""
                INSERT INTO play_log
                    (uid, drama_id, episode_id, episode_no, started_at, last_at,
                     max_position_sec, duration_sec, finished)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, 900000000L + seq, 90001L, 90002L, seq,
                OLD.atDay(5).atTime(10, 0).plusMinutes(seq),
                OLD.atDay(5).atTime(10, 3).plusMinutes(seq),
                finished ? 180 : 30, 180, finished ? 1 : 0);
    }

    /** 把最早的分区拆出一个月 2024-01；已有就复用 */
    private void ensureOldPartition() {
        if (partitionExists(OLD_PARTITION)) {
            return;
        }
        Map<String, Object> first = jdbc.queryForMap("""
                SELECT PARTITION_NAME AS name, PARTITION_DESCRIPTION AS bounds
                FROM information_schema.PARTITIONS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'play_log'
                  AND PARTITION_NAME IS NOT NULL AND PARTITION_NAME <> 'pmax'
                ORDER BY PARTITION_ORDINAL_POSITION
                LIMIT 1
                """);
        String name = (String) first.get("name");
        String bounds = String.valueOf(first.get("bounds"));
        ddl.execute("ALTER TABLE play_log REORGANIZE PARTITION " + name + " INTO ("
                + "PARTITION " + OLD_PARTITION + " VALUES LESS THAN ('2024-02-01 00:00:00.000'), "
                + "PARTITION " + name + " VALUES LESS THAN (" + bounds + "))");
    }

    private boolean partitionExists(String name) {
        Long n = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.PARTITIONS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'play_log' AND PARTITION_NAME = ?
                """, Long.class, name);
        return n != null && n > 0;
    }

    private static String unzip(InputStream in) throws Exception {
        try (GZIPInputStream gz = new GZIPInputStream(in);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            gz.transferTo(out);
            return out.toString(StandardCharsets.UTF_8);
        }
    }
}