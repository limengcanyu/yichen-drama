package com.yichen.drama.common.schedule;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("P18-02 定时任务分布式锁")
class SchedulerLockTest {

    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> valueOps = mock(ValueOperations.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final SchedulerLock lock = new SchedulerLock(redis);

    private void stubRedis() {
        when(redis.opsForValue()).thenReturn(valueOps);
    }

    @Test
    @DisplayName("拿到锁：执行任务，结束后释放")
    void runsAndReleases() {
        stubRedis();
        when(valueOps.setIfAbsent(eq("yc:v1:sched:heat.flush"), anyString(), any(Duration.class)))
                .thenReturn(true);
        when(redis.execute(any(RedisScript.class), anyList(), any())).thenReturn(1L);
        AtomicInteger runs = new AtomicInteger();

        boolean executed = lock.tryRun("heat.flush", Duration.ofMinutes(4), runs::incrementAndGet);

        assertThat(executed).isTrue();
        assertThat(runs.get()).isEqualTo(1);
        verify(redis).execute(any(RedisScript.class), eq(List.of("yc:v1:sched:heat.flush")),
                eq(lock.instanceId()));
    }

    @Test
    @DisplayName("锁在别人手上：不执行，也不去释放别人的锁")
    void skipsWhenHeldElsewhere() {
        stubRedis();
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(false);
        AtomicInteger runs = new AtomicInteger();

        boolean executed = lock.tryRun("order.expire", Duration.ofSeconds(48), runs::incrementAndGet);

        assertThat(executed).isFalse();
        assertThat(runs.get()).isZero();
        verify(redis, never()).execute(any(RedisScript.class), anyList(), any());
    }

    @Test
    @DisplayName("Redis 不可用：fail-open，任务照跑")
    void failsOpen() {
        stubRedis();
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenThrow(new RedisConnectionFailureException("connection refused"));
        AtomicInteger runs = new AtomicInteger();

        boolean executed = lock.tryRun("alert.check", Duration.ofMinutes(4), runs::incrementAndGet);

        assertThat(executed).isTrue();
        assertThat(runs.get()).isEqualTo(1);
        // 没拿到锁就没有释放动作
        verify(redis, never()).execute(any(RedisScript.class), anyList(), any());
    }

    @Test
    @DisplayName("TTL 按传入的任务预算写进 SET NX PX")
    void ttlComesFromCaller() {
        stubRedis();
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        when(redis.execute(any(RedisScript.class), anyList(), any())).thenReturn(1L);
        ArgumentCaptor<Duration> ttl = ArgumentCaptor.forClass(Duration.class);

        lock.tryRun("reconcile.daily", Duration.ofMinutes(30), () -> {
        });

        verify(valueOps).setIfAbsent(eq("yc:v1:sched:reconcile.daily"), anyString(), ttl.capture());
        assertThat(ttl.getValue()).isEqualTo(Duration.ofMinutes(30));
    }

    @Test
    @DisplayName("任务抛异常：异常照常上抛，锁仍然释放")
    void releasesEvenWhenTaskFails() {
        stubRedis();
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        when(redis.execute(any(RedisScript.class), anyList(), any())).thenReturn(1L);

        assertThatCode(() -> lock.tryRun("partition.daily", Duration.ofMinutes(30), () -> {
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);

        verify(redis).execute(any(RedisScript.class), anyList(), any());
    }

    @Test
    @DisplayName("释放失败不影响任务结果：最坏等 TTL 过期")
    void releaseFailureIsSwallowed() {
        stubRedis();
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        when(redis.execute(any(RedisScript.class), anyList(), any()))
                .thenThrow(new RedisConnectionFailureException("gone"));
        AtomicInteger runs = new AtomicInteger();

        assertThatCode(() -> lock.tryRun("heat.recompute", Duration.ofMinutes(30), runs::incrementAndGet))
                .doesNotThrowAnyException();
        assertThat(runs.get()).isEqualTo(1);
    }
}