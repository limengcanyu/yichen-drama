package com.yichen.drama.media.playback.service;

import com.yichen.drama.media.playback.config.PlayLogProperties;
import com.yichen.drama.media.playback.domain.PlayLogPartitionRules;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * P19-02 的失败路径：归档不成功就不许 DROP。
 * 这里用 mock 把「对象存储挂了」这件事精确注入，不依赖真存储的故障演练。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("P19-02 归档失败时保留分区")
class PlayLogPartitionArchiveTest {

    private static final YearMonth OLD_A = YearMonth.of(2024, 1);
    private static final YearMonth OLD_B = YearMonth.of(2024, 2);

    @Mock
    private JdbcTemplate jdbc;
    @Mock
    private JdbcTemplate ddl;
    @Mock
    private ObjectProvider<JdbcTemplate> ddlProvider;
    @Mock
    private PlayLogArchiveService archiveService;

    private PlayLogPartitionService service;

    @BeforeEach
    void setUp() {
        service = new PlayLogPartitionService(jdbc, ddlProvider, new PlayLogProperties(), archiveService);
        when(ddlProvider.getIfAvailable()).thenReturn(ddl);
        when(jdbc.queryForList(anyString(), eq(String.class), eq("play_log")))
                .thenReturn(partitions());
        doReturn(false).when(jdbc).query(anyString(), any(ResultSetExtractor.class));
    }

    @Test
    @DisplayName("全部归档失败：一个分区都不删，error 日志由服务自己打")
    void maintain_shouldKeepPartitionsWhenAllArchivesFail() {
        when(archiveService.archive(OLD_A)).thenReturn(
                new PlayLogArchiveService.ArchiveOutcome(OLD_A, "p202401", false, "boom"));
        when(archiveService.archive(OLD_B)).thenReturn(
                new PlayLogArchiveService.ArchiveOutcome(OLD_B, "p202402", false, "boom"));

        service.maintain();

        verify(ddl, never()).execute(contains("DROP PARTITION"));
    }

    @Test
    @DisplayName("部分成功：只删归档成功的那个月")
    void maintain_shouldDropOnlyArchivedPartitions() {
        when(archiveService.archive(OLD_A)).thenReturn(
                new PlayLogArchiveService.ArchiveOutcome(OLD_A, "p202401", true, "ARCHIVED"));
        when(archiveService.archive(OLD_B)).thenReturn(
                new PlayLogArchiveService.ArchiveOutcome(OLD_B, "p202402", false, "boom"));

        service.maintain();

        verify(ddl).execute("ALTER TABLE play_log DROP PARTITION p202401");
    }

    @Test
    @DisplayName("单轮预算：过期分区多于上限时，只处理前 N 个")
    void maintain_shouldRespectArchiveBudget() {
        PlayLogProperties props = new PlayLogProperties();
        props.setArchiveMaxPerRun(1);
        service = new PlayLogPartitionService(jdbc, ddlProvider, props, archiveService);
        when(archiveService.archive(OLD_A)).thenReturn(
                new PlayLogArchiveService.ArchiveOutcome(OLD_A, "p202401", true, "ARCHIVED"));

        service.maintain();

        verify(archiveService).archive(OLD_A);
        verify(archiveService, never()).archive(OLD_B);
    }

    /** 当前月到 +3 月（保证不缺分区），再加两个过期月、兜底 pmax */
    private static List<String> partitions() {
        YearMonth now = YearMonth.now(ZoneId.of("Asia/Shanghai"));
        List<String> names = new ArrayList<>();
        names.add(PlayLogPartitionRules.name(OLD_A));
        names.add(PlayLogPartitionRules.name(OLD_B));
        for (int i = 0; i <= 3; i++) {
            names.add(PlayLogPartitionRules.name(now.plusMonths(i)));
        }
        names.add(PlayLogPartitionRules.PMAX);
        return names;
    }
}