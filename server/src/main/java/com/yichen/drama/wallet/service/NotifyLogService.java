package com.yichen.drama.wallet.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 支付通知留痕（P19-03）。成功失败都写，写不进去也不能挡住主流程——
 * 这条记录是事后查账的证据，但它挂掉不该让用户丢金币。
 */
@Service
public class NotifyLogService {

    private static final Logger log = LoggerFactory.getLogger(NotifyLogService.class);
    private static final int MAX_RAW = 4000;

    private final JdbcTemplate jdbc;

    public NotifyLogService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void record(String channel, String orderNo, String channelNo, long amountCents,
                       String signResult, String processResult, String rawBody) {
        try {
            jdbc.update("""
                    INSERT INTO recharge_notify
                        (channel, order_no, channel_no, amount_cents, sign_result,
                         process_result, raw_body)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, channel == null ? "" : channel,
                    orderNo == null ? "" : orderNo,
                    channelNo == null ? "" : channelNo,
                    amountCents,
                    signResult == null ? "" : signResult,
                    processResult == null ? "" : processResult,
                    truncate(rawBody));
        } catch (RuntimeException e) {
            log.warn("write recharge_notify failed (channel={}, orderNo={}): {}",
                    channel, orderNo, e.getMessage());
        }
    }

    private static String truncate(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.length() <= MAX_RAW ? raw : raw.substring(0, MAX_RAW);
    }
}