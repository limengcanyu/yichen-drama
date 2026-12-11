package com.yichen.drama.media.playback.job;

import com.yichen.drama.media.playback.domain.PlayLogPartitionRules;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 分区维护任务会真改表结构，所以只在 DB 门控下跑，且只动「空分区」。
 * ./mvnw test -Dyc.it.db=true -Dtest=PlayLogPartitionJobTest
 * ahead-months 调大到 12，保证有可验证的补分区路径。
 */
@SpringBootTest(properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=false",
        "yichen.drama.play-log.ahead-months=12"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P3-07 分区维护")
class PlayLogPartitionJobTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private PlayLogPartitionJob job;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("当前月与未来分区都在，重复执行不报错也不多建")
    void maintainIsIdempotent() {
        job.maintain();
        Set<String> first = partitions();
        job.maintain();
        Set<String> second = partitions();

        assertThat(second).isEqualTo(first);
        String current = PlayLogPartitionRules.name(YearMonth.now(ZONE));
        assertThat(first).contains(current);
        assertThat(first).contains(PlayLogPartitionRules.PMAX);
    }

    @Test
    @DisplayName("缺一个未来分区时能从 pmax 拆出来")
    void recreatesMissingFuturePartition() {
        YearMonth target = YearMonth.now(ZONE).plusMonths(12);
        String name = PlayLogPartitionRules.name(target);

        if (partitions().contains(name)) {
            Integer rows = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM play_log PARTITION (" + name + ")", Integer.class);
            // 只有空分区才敢删，测完让它自己补回来
            assertThat(rows).isZero();
            jdbc.execute("ALTER TABLE play_log DROP PARTITION " + name);
        }
        assertThat(partitions()).doesNotContain(name);

        job.maintain();

        assertThat(partitions()).contains(name);
        assertThat(partitions()).contains(PlayLogPartitionRules.PMAX);
    }

    private Set<String> partitions() {
        List<String> names = jdbc.queryForList("""
                SELECT PARTITION_NAME
                FROM information_schema.PARTITIONS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = 'play_log'
                  AND PARTITION_NAME IS NOT NULL
                ORDER BY PARTITION_ORDINAL_POSITION
                """, String.class);
        return new LinkedHashSet<>(names);
    }
}