package com.yichen.drama.wallet.service;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.wallet.domain.CoinBizType;
import com.yichen.drama.wallet.domain.RechargeStatus;
import com.yichen.drama.wallet.entity.RechargeOrderEntity;
import com.yichen.drama.wallet.mapper.RechargeOrderMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 支付成功的事务：改订单状态 + 发币，必须同一事务。
 * 条件更新（status=0）保证并发重复回调只有一个能改成功，另一个走「已支付」分支。
 */
@Service
public class OrderTxService {

    private final RechargeOrderMapper orderMapper;
    private final WalletService walletService;

    public OrderTxService(RechargeOrderMapper orderMapper, WalletService walletService) {
        this.orderMapper = orderMapper;
        this.walletService = walletService;
    }

    @Transactional
    public Outcome markPaid(long orderId, String channelNo, long paidCents) {
        RechargeOrderEntity order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException(ErrorCode.ORDER_NOT_FOUND);
        }
        if (paidCents != order.getAmountCents()) {
            // 少付或多付都不发币：金额以平台订单为准，渠道只负责告知实付
            throw new BizException(ErrorCode.ORDER_AMOUNT_MISMATCH);
        }
        if (Integer.valueOf(RechargeStatus.PAID).equals(order.getStatus())) {
            return Outcome.ALREADY_PAID;
        }
        if (!Integer.valueOf(RechargeStatus.PENDING).equals(order.getStatus())) {
            throw new BizException(ErrorCode.ORDER_ALREADY_PROCESSED);
        }

        int rows = orderMapper.markPaid(orderId, channelNo);
        if (rows == 0) {
            // 并发下另一个回调先改成功了
            RechargeOrderEntity latest = orderMapper.selectById(orderId);
            if (latest != null && Integer.valueOf(RechargeStatus.PAID).equals(latest.getStatus())) {
                return Outcome.ALREADY_PAID;
            }
            throw new BizException(ErrorCode.ORDER_ALREADY_PROCESSED);
        }

        walletService.grant(order.getUid(), order.getCoins(), CoinBizType.RECHARGE,
                order.getOrderNo(), "充值 " + order.getCoins() + " 金币");
        return Outcome.PAID;
    }

    public enum Outcome {
        PAID,
        ALREADY_PAID
    }
}
