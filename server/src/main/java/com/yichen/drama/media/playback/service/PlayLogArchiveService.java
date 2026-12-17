package com.yichen.drama.media.playback.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.media.playback.config.PlayLogProperties;
import com.yichen.drama.media.playback.domain.PlayLogArchiveRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/**
 * play_log 过期分区归档（P19-02）。
 *
 * <p>一句话：删分区之前，把整月明细压成 NDJSON.gz 放进对象存储，并在台账里记下行数与校验和。
 * 归档失败就不删——多留一个月只花几百 MB，丢一个月明细不可恢复。
 *
 * <p>幂等：同月已有 SUCCEEDED 记录时不再导出，直接允许删除。重试成功会写新 key，
 * 不覆盖旧对象，避免「台账指向不存在的内容」。
 */
@Service
public class PlayLogArchiveService {

    private static final Logger log = LoggerFactory.getLogger(PlayLogArchiveService.class);
    private static final String TABLE = "play_log";

    private final JdbcTemplate jdbc;
    private final ObjectStorage storage;
    private final PlayLogProperties props;
    private final ObjectMapper json;

    public PlayLogArchiveService(JdbcTemplate jdbc, ObjectStorage storage,
                                 PlayLogProperties props, ObjectMapper json) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.props = props;
        this.json = json;
    }

    /**
     * 归档一个月。返回是否「可以安全删除该分区」。
     * 不抛异常：失败要落台账、要让分区留下，由调用方决定后续。
     */
    public ArchiveOutcome archive(YearMonth month) {
        String partition = PlayLogArchiveRules.partitionName(month);
        if (!props.isArchiveEnabled()) {
            log.warn("play_log archive disabled, partition {} will be dropped without archive", partition);
            return new ArchiveOutcome(month, partition, true, "DISABLED");
        }
        if (alreadySucceeded(month)) {
            return new ArchiveOutcome(month, partition, true, "ALREADY");
        }

        Path tmp = null;
        try {
            long expected = countRows(month);
            tmp = Files.createTempFile("play-log-" + PlayLogArchiveRules.monthLabel(month), ".ndjson.gz");
            long exported = export(tmp, month);
            if (exported != expected) {
                throw new IllegalStateException("导出行数 " + exported + " 与库内计数 " + expected + " 不一致");
            }
            String key = PlayLogArchiveRules.objectKey(props.archivePrefix(), month,
                    System.currentTimeMillis());
            long bytes = Files.size(tmp);
            String sha256 = sha256(tmp);
            storage.put(key, tmp, "application/gzip");
            record(month, partition, key, exported, bytes, sha256,
                    PlayLogArchiveRules.STATUS_SUCCEEDED, "");
            log.info("archived play_log partition {} -> {} ({} rows, {} bytes)", partition, key,
                    exported, bytes);
            return new ArchiveOutcome(month, partition, true, "ARCHIVED");
        } catch (Exception e) {
            String reason = PlayLogArchiveRules.shortReason(e);
            log.error("archive play_log partition {} failed, partition kept: {}", partition, reason, e);
            record(month, partition, "", 0, 0, "",
                    PlayLogArchiveRules.STATUS_FAILED, reason);
            return new ArchiveOutcome(month, partition, false, reason);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // 临时文件删不掉不影响归档结果，交给系统清理
                }
            }
        }
    }

    /** 最近归档记录，后台只读 */
    public List<ArchiveRow> recent(int limit) {
        int size = Math.min(Math.max(limit, 1), 100);
        return jdbc.query("""
                SELECT archive_month, partition_name, object_key, row_count, byte_size, sha256,
                       status, fail_reason, created_at
                FROM play_log_archive
                ORDER BY id DESC
                LIMIT ?
                """, (rs, i) -> new ArchiveRow(
                rs.getString("archive_month"),
                rs.getString("partition_name"),
                rs.getString("object_key"),
                rs.getLong("row_count"),
                rs.getLong("byte_size"),
                rs.getString("sha256"),
                rs.getString("status"),
                rs.getString("fail_reason"),
                rs.getObject("created_at", LocalDateTime.class)
                        .atZone(java.time.ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()),
                size);
    }

    private boolean alreadySucceeded(YearMonth month) {
        Long n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM play_log_archive WHERE archive_month = ? AND status = ?",
                Long.class, PlayLogArchiveRules.monthLabel(month),
                PlayLogArchiveRules.STATUS_SUCCEEDED);
        return n != null && n > 0;
    }

    private long countRows(YearMonth month) {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM " + TABLE
                        + " WHERE started_at >= ? AND started_at < ?", Long.class,
                month.atDay(1).atStartOfDay(), month.plusMonths(1).atDay(1).atStartOfDay());
        return n == null ? 0 : n;
    }

    /** 按 id 升序逐行写 NDJSON，返回行数 */
    private long export(Path target, YearMonth month) throws IOException {
        String sql = "SELECT id, uid, drama_id, episode_id, episode_no, started_at, last_at,"
                + " max_position_sec, duration_sec, finished FROM " + TABLE
                + " WHERE started_at >= ? AND started_at < ? ORDER BY id";
        long[] rows = {0};
        try (OutputStream raw = Files.newOutputStream(target);
             GZIPOutputStream out = new GZIPOutputStream(raw, 64 * 1024)) {
            jdbc.query(sql, rs -> {
                Map<String, Object> line = new LinkedHashMap<>();
                line.put("id", rs.getLong("id"));
                line.put("uid", rs.getLong("uid"));
                line.put("dramaId", rs.getLong("drama_id"));
                line.put("episodeId", rs.getLong("episode_id"));
                line.put("episodeNo", rs.getInt("episode_no"));
                line.put("startedAt", text(rs.getObject("started_at", LocalDateTime.class)));
                line.put("lastAt", text(rs.getObject("last_at", LocalDateTime.class)));
                line.put("maxPositionSec", rs.getInt("max_position_sec"));
                line.put("durationSec", rs.getInt("duration_sec"));
                line.put("finished", rs.getInt("finished") == 1);
                try {
                    out.write(json.writeValueAsBytes(line));
                    out.write('\n');
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                rows[0]++;
            }, month.atDay(1).atStartOfDay(), month.plusMonths(1).atDay(1).atStartOfDay());
        }
        return rows[0];
    }

    private static String text(LocalDateTime t) {
        return t == null ? null : t.toString();
    }

    private static String sha256(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (var in = Files.newInputStream(file)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                digest.update(buf, 0, n);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private void record(YearMonth month, String partition, String key, long rows, long bytes,
                        String sha256, String status, String reason) {
        try {
            jdbc.update("""
                    INSERT INTO play_log_archive
                        (archive_month, partition_name, object_key, row_count, byte_size, sha256,
                         status, fail_reason)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, PlayLogArchiveRules.monthLabel(month), partition, key, rows, bytes, sha256,
                    status, reason);
        } catch (RuntimeException e) {
            // 台账写不进去也要把原因喊出来：分区会被留下，但需要人知道
            log.error("write play_log_archive ledger failed for {}: {}", partition, e.getMessage());
        }
    }

    /** removable=true 才允许 DROP 该分区；note 用于日志与状态 */
    public record ArchiveOutcome(YearMonth month, String partition, boolean removable, String note) {
    }

    public record ArchiveRow(String month, String partition, String objectKey, long rowCount,
                             long byteSize, String sha256, String status, String failReason,
                             long createdAt) {
    }
}