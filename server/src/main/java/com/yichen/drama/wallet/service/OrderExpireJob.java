package com.yichen.drama.wallet.service;

import com.yichen.drama.common.schedule.SchedulerLock;
import com.yichen.drama.wallet.config.PayProperties;
import com.yichen.drama.wallet.mapper.RechargeOrderMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 每分钟把过期的待支付订单置为已关闭。
 * 多实例下靠 {@link SchedulerLock} 收敛：两条 SQL 同时扫同一批单会互等进行锁。
 * 关单只是清理噪音，不阻断迟到的支付回调（见 OrderTxService）。
 */
@Component
public class OrderExpireJob {

    private static final Logger log = LoggerFactory.getLogger(OrderExpireJob.class);
    private static final int BATCH = 200;
    private static final int MAX_BATCHES = 10;

    /** 1 分钟一次，锁给 48 秒：关单是分钟级动作，锁不该跨到下一轮 */
    private static final Duration LOCK_TTL = Duration.ofSeconds(48);

    private final RechargeOrderMapper orderMapper;
    private final PayProperties props;
    private final SchedulerLock lock;

    public OrderExpireJob(RechargeOrderMapper orderMapper, PayProperties props, SchedulerLock lock) {
        this.orderMapper = orderMapper;
        this.props = props;
        this.lock = lock;
    }

    @Scheduled(cron = "0 * * * * *", zone = "Asia/Shanghai")
    public void scheduled() {
        if (!props.isExpireJobEnabled()) {
            return;
        }
        lock.tryRun("order.expire", LOCK_TTL, this::runOnce);
    }

    private void runOnce() {
        int closed = closeExpired();
        if (closed > 0) {
            log.info("closed {} expired recharge orders", closed);
        }
    }

    /** 循环分批关，防止某次积压太多把一条 SQL 拖成锁等待；返回总共关闭的行数 */
    public int closeExpired() {
        int total = 0;
        for (int i = 0; i < MAX_BATCHES; i++) {
            int rows = orderMapper.closeExpiredBatch(BATCH);
            total += rows;
            if (rows < BATCH) {
                break;
            }
        }
        return total;
    }
}