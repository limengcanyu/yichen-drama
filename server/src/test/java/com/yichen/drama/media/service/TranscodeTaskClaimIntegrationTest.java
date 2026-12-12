package com.yichen.drama.media.service;

import com.yichen.drama.media.domain.TranscodeStatus;
import com.yichen.drama.media.entity.TranscodeTaskEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 抢占与状态迁移打到真 MySQL（默认不跑）：
 * ./mvnw test -Dyc.it.db=true -Dtest=TranscodeTaskClaimIntegrationTest
 * 需要 local compose 的 MySQL 已启动；关掉 Worker 与建桶，避免后台线程插手。
 */
@SpringBootTest(properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=false"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
class TranscodeTaskClaimIntegrationTest {

    @Autowired
    private TranscodeTaskService service;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM transcode_task");
    }

    @Test
    @DisplayName("两个 Worker 同时抢：拿到不同任务，任务都进入处理中")
    void claimNext_shouldNotHandSameTaskToTwoWorkers() throws Exception {
        service.createTask(9101, 1, "drama/9101/ep1/src/a.mp4");
        service.createTask(9101, 2, "drama/9101/ep2/src/b.mp4");
        // 守住前提：两条任务真的入队了。若这里就不是 2，说明有别的后台 Worker 在抢，
        // 下面的断言失败会指向错误的地方。
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM transcode_task WHERE status = ?", Integer.class,
                TranscodeStatus.PENDING.code())).isEqualTo(2);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<TranscodeTaskEntity>> futures = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return service.claimNext();
                }));
            }
            start.countDown();

            TranscodeTaskEntity a = futures.get(0).get();
            TranscodeTaskEntity b = futures.get(1).get();

            assertThat(a).as("两个 Worker 抢两条任务，第一个不该空手").isNotNull();
            assertThat(b).as("两个 Worker 抢两条任务，第二个不该空手").isNotNull();
            assertThat(a.getId()).isNotEqualTo(b.getId());
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM transcode_task WHERE status = ?", Integer.class,
                    TranscodeStatus.RUNNING.code())).isEqualTo(2);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("队列空时抢占返回 null，不抛异常")
    void claimNext_shouldReturnNullWhenEmpty() {
        assertThat(service.claimNext()).isNull();
    }

    @Test
    @DisplayName("失败重试到上限才终结，回队列时清掉开始时间")
    void markFailed_shouldRequeueThenFail() {
        Long id = service.createTask(9102, 1, "drama/9102/ep1/src/a.mp4");

        for (int attempt = 1; attempt <= 2; attempt++) {
            TranscodeTaskEntity task = service.claimNext();
            assertThat(task.getId()).isEqualTo(id);
            assertThat(service.markFailed(task, "ffmpeg exit 1")).isEqualTo(TranscodeStatus.PENDING);
            assertThat(jdbc.queryForObject(
                    "SELECT started_at FROM transcode_task WHERE id = ?", java.sql.Timestamp.class, id))
                    .isNull();
        }

        TranscodeTaskEntity third = service.claimNext();
        assertThat(service.markFailed(third, "ffmpeg exit 1 again")).isEqualTo(TranscodeStatus.FAILED);

        Integer status = jdbc.queryForObject("SELECT status FROM transcode_task WHERE id = ?", Integer.class, id);
        Integer retry = jdbc.queryForObject("SELECT retry_count FROM transcode_task WHERE id = ?", Integer.class, id);
        assertThat(status).isEqualTo(TranscodeStatus.FAILED.code());
        assertThat(retry).isEqualTo(3);
    }

    @Test
    @DisplayName("成功后不可再次抢占")
    void markSuccess_shouldRemoveTaskFromQueue() {
        service.createTask(9103, 1, "drama/9103/ep1/src/a.mp4");

        TranscodeTaskEntity task = service.claimNext();
        service.markSuccess(task.getId(), task.getStatus());

        assertThat(service.claimNext()).isNull();
        assertThat(jdbc.queryForObject("SELECT status FROM transcode_task WHERE id = ?",
                Integer.class, task.getId())).isEqualTo(TranscodeStatus.SUCCESS.code());
    }
}