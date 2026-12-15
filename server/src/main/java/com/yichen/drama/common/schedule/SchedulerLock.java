package com.yichen.drama.common.schedule;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * 多实例部署时把定时任务收敛成「只有一个实例真跑」。
 *
 * <p>七个 {@code @Scheduled} 里，除了转码 Worker 靠 {@code SKIP LOCKED} 抢占（多实例并行是
 * 期望行为）之外，其余六个重复执行都会出问题：热度翻倍、告警双发、过期单两条 SQL 互等、
 * 分区 DDL 冲突。这里用 Redis 的 {@code SET NX PX} 做一把短锁，跑完就放。
 *
 * <p>三个刻意的取舍：
 * <ul>
 *   <li><b>fail-open</b>：拿锁抛异常（Redis 挂了）时照常执行任务。锁是防重复，不是防错误；
 *       fail-closed 会把缓存故障升级成业务停摆，而单实例部署本来就没有重复问题。</li>
 *   <li><b>不做续期</b>：TTL 按任务预算给（周期的 80%），任务真跑超时就让另一个实例进来。
 *       比「锁被永久持有、任务再也不跑」好，本项目任务都是幂等或带条件更新的。</li>
 *   <li><b>释放要比对 value</b>：锁超时后被别的实例拿走时，不能把别人的锁删掉。</li>
 * </ul>
 */
@Component
public class SchedulerLock {

    private static final Logger log = LoggerFactory.getLogger(SchedulerLock.class);
    static final String KEY_PREFIX = "yc:v1:sched:";

    /** 只有 value 还是自己才删，避免删掉超时后别人拿到的锁 */
    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redis;
    private final String instanceId;

    public SchedulerLock(StringRedisTemplate redis) {
        this.redis = redis;
        this.instanceId = buildInstanceId();
    }

    /**
     * 尝试执行。拿到锁、或者 Redis 不可用时执行任务并返回 true；别的实例正在跑则返回 false。
     *
     * @param name 任务名，同一任务在所有实例上用同一个名字（如 {@code heat.flush}）
     * @param ttl  锁的存活时间，取「周期 × 0.8」这类预算，不做续期
     */
    public boolean tryRun(String name, Duration ttl, Runnable task) {
        String key = KEY_PREFIX + name;
        boolean acquired;
        try {
            acquired = Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, instanceId, ttl));
        } catch (RuntimeException e) {
            // fail-open：宁可重复跑，也别因为缓存故障让任务停摆
            log.warn("scheduler lock unavailable, running anyway: name={}, err={}", name, e.getMessage());
            task.run();
            return true;
        }
        if (!acquired) {
            log.debug("scheduler task skipped, another instance holds the lock: name={}", name);
            return false;
        }
        try {
            task.run();
        } finally {
            release(key, name);
        }
        return true;
    }

    private void release(String key, String name) {
        try {
            Long deleted = redis.execute(RELEASE_SCRIPT, List.of(key), instanceId);
            if (deleted != null && deleted == 0L) {
                log.debug("scheduler lock already expired or taken over: name={}", name);
            }
        } catch (RuntimeException e) {
            // 释放失败最坏的结果是等 TTL 自然过期，不值得把任务结果变成异常
            log.warn("scheduler lock release failed: name={}, err={}", name, e.getMessage());
        }
    }

    /** 实例标识：主机名 + PID + 随机串。重启后不会与旧锁撞名，方便排查是哪台机器在跑。 */
    private static String buildInstanceId() {
        String host;
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            host = "unknown";
        }
        String pid = ManagementFactory.getRuntimeMXBean().getName().split("@")[0];
        return host + "-" + pid + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    String instanceId() {
        return instanceId;
    }
}