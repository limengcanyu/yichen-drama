package com.yichen.drama.wallet.service;

import com.yichen.drama.wallet.config.PayProperties;
import com.yichen.drama.wallet.mapper.RechargeOrderMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 每分钟把过期的待支付订单置为已关闭。
 * 单机跑：多实例部署时要先换成分布式锁（DB 抢占或 ShedLock），否则同一批单会被重复扫。
 * 关单只是清理噪音，不阻断迟到的支付回调（见 OrderTxService）。
 */
@Component
public class OrderExpireJob {

    private static final Logger log = LoggerFactory.getLogger(OrderExpireJob.class);
    private static final int BATCH = 200;
    private static final int MAX_BATCHES = 10;

    private final RechargeOrderMapper orderMapper;
    private final PayProperties props;

    public OrderExpireJob(RechargeOrderMapper orderMapper, PayProperties props) {
        this.orderMapper = orderMapper;
        this.props = props;
    }

    @Scheduled(cron = "0 * * * * *", zone = "Asia/Shanghai")
    public void scheduled() {
        if (!props.isExpireJobEnabled()) {
            return;
        }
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