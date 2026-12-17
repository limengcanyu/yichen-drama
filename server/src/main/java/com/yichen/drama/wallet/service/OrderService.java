package com.yichen.drama.wallet.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.wallet.api.OrderResp;
import com.yichen.drama.wallet.api.PackageResp;
import com.yichen.drama.wallet.api.PayCallbackReq;
import com.yichen.drama.wallet.config.PayProperties;
import com.yichen.drama.wallet.domain.PaySignature;
import com.yichen.drama.wallet.domain.RechargePackage;
import com.yichen.drama.wallet.domain.RechargeStatus;
import com.yichen.drama.wallet.entity.RechargeOrderEntity;
import com.yichen.drama.wallet.pay.PayChannel;
import com.yichen.drama.wallet.pay.PayChannelRegistry;
import com.yichen.drama.wallet.pay.PayNotification;
import com.yichen.drama.wallet.mapper.RechargeOrderMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 充值下单与支付回调。
 * 内测走 Mock 渠道：创建订单后调 /orders/{no}/mock-pay 即视为支付成功；
 * 回调接口同时按真实渠道的做法实现验签与幂等，接真渠道只需换签名与下单参数。
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final RechargeOrderMapper orderMapper;
    private final OrderTxService orderTxService;
    private final PayProperties props;
    private final PayChannelRegistry channels;
    private final NotifyLogService notifyLog;

    public OrderService(RechargeOrderMapper orderMapper, OrderTxService orderTxService,
                        PayProperties props, PayChannelRegistry channels,
                        NotifyLogService notifyLog) {
        this.orderMapper = orderMapper;
        this.orderTxService = orderTxService;
        this.props = props;
        this.channels = channels;
        this.notifyLog = notifyLog;
    }

    public List<PackageResp> packages() {
        return RechargePackage.ALL.stream()
                .map(p -> new PackageResp(p.id(), p.coins(), p.amountCents(), p.label()))
                .toList();
    }

    public OrderResp create(long uid, int packageId) {
        RechargePackage pkg = RechargePackage.of(packageId);
        if (pkg == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "充值套餐不存在");
        }
        // 渠道必须存在且已开通，否则下单成功也付不了
        PayChannel channel = channels.require(props.getChannel());
        LocalDateTime now = LocalDateTime.now();
        RechargeOrderEntity order = new RechargeOrderEntity();
        order.setUid(uid);
        order.setPackageId(pkg.id());
        order.setCoins(pkg.coins());
        order.setAmountCents(pkg.amountCents());
        order.setChannel(channel.code());
        order.setStatus(RechargeStatus.PENDING);
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        // 待支付单必须有截止时间，否则永远不会被清理
        order.setExpireAt(now.plusMinutes(props.ttlMinutes()));
        // 单号带秒级时间与随机，撞了重试一次即可（唯一键兜底）
        for (int attempt = 0; attempt < 3; attempt++) {
            order.setOrderNo(PaySignature.newOrderNo(LocalDateTime.now()));
            try {
                orderMapper.insert(order);
                return toResp(order);
            } catch (DuplicateKeyException e) {
                log.warn("order no collision, retry {}", order.getOrderNo());
            }
        }
        throw new BizException(ErrorCode.SYSTEM_ERROR, "下单失败，请稍后再试");
    }

    public OrderResp get(long uid, String orderNo) {
        RechargeOrderEntity order = requireOwned(uid, orderNo);
        if (closeIfExpired(order)) {
            order = orderMapper.selectById(order.getId());
        }
        return toResp(order);
    }

    /** 内测模拟支付：等价于渠道通知支付成功 */
    public OrderResp mockPay(long uid, String orderNo) {
        if (!props.isMockEnabled()) {
            throw new BizException(ErrorCode.PAY_CHANNEL_DISABLED, "模拟支付已关闭");
        }
        RechargeOrderEntity order = requireOwned(uid, orderNo);
        if (closeIfExpired(order)) {
            // 模拟支付没有「钱已收」的问题，过期就直接拒，让用户重新下单
            throw new BizException(ErrorCode.ORDER_EXPIRED);
        }
        orderTxService.markPaid(order.getId(), "MOCK-" + orderNo, order.getAmountCents());
        return toResp(requireOwned(uid, orderNo));
    }

    /**
     * Mock 渠道回调：JSON 体 + X-Yc-Sign 头。渠道判定与验签都交给 {@link PayChannel}，
     * 出错仍按原错误码抛出（40005 验签、40004 金额），不改变既有调用方的预期。
     */
    public OrderResp callback(String channelCode, String sign, PayCallbackReq req) {
        PayChannel channel = channels.require(channelCode);
        Map<String, String> params = new LinkedHashMap<>();
        params.put("orderNo", req.orderNo());
        params.put("channelNo", req.channelNo());
        params.put("amountCents", String.valueOf(req.amountCents()));
        params.put("sign", sign == null ? "" : sign);
        PayNotification notification = channel.parseNotify(params);
        RechargeOrderEntity order = findByOrderNo(notification.orderNo());
        // 渠道与订单对不上按不存在处理，不泄露订单存在性
        if (order == null || !channel.code().equalsIgnoreCase(order.getChannel())) {
            throw new BizException(ErrorCode.ORDER_NOT_FOUND);
        }
        settle(order, notification, params.toString());
        return toResp(orderMapper.selectById(order.getId()));
    }

    /**
     * 支付宝异步通知入口（P19-03）。返回是否 ack：支付宝只认纯文本 success，
     * 回 failure 会触发重试，所以只有「我们已经安全处理完」才回 success。
     */
    public NotifyResult notify(String channelCode, Map<String, String> params, String rawBody) {
        PayChannel channel = channels.find(channelCode);
        if (channel == null) {
            notifyLog.record(channelCode, params.getOrDefault("out_trade_no", ""), "", 0,
                    "INVALID", "REJECTED", rawBody);
            return new NotifyResult(false, "渠道不存在");
        }
        PayNotification notification;
        try {
            notification = channel.parseNotify(params);
        } catch (BizException e) {
            log.warn("pay notify rejected (channel={}): {}", channelCode, e.getMessage());
            notifyLog.record(channelCode, params.getOrDefault("out_trade_no", ""), "", 0,
                    "INVALID", "REJECTED", rawBody);
            return new NotifyResult(false, e.getMessage());
        }
        RechargeOrderEntity order = findByOrderNo(notification.orderNo());
        if (order == null || !channel.code().equalsIgnoreCase(order.getChannel())) {
            notifyLog.record(channelCode, notification.orderNo(), notification.channelNo(),
                    notification.amountCents(), "PASS", "NOT_FOUND", rawBody);
            return new NotifyResult(false, "订单不存在");
        }
        if (!notification.paid()) {
            // 中间态（如 WAIT_BUYER_PAY）不发币，但要 ack，否则渠道会一直重试
            notifyLog.record(channelCode, notification.orderNo(), notification.channelNo(),
                    notification.amountCents(), "PASS", "IGNORED", rawBody);
            return new NotifyResult(true, "已忽略未成功状态 " + notification.rawStatus());
        }
        try {
            settle(order, notification, rawBody);
        } catch (BizException e) {
            String result = e.errorCode() == ErrorCode.ORDER_AMOUNT_MISMATCH
                    ? "AMOUNT_MISMATCH" : "REJECTED";
            notifyLog.record(channelCode, notification.orderNo(), notification.channelNo(),
                    notification.amountCents(), "PASS", result, rawBody);
            return new NotifyResult(false, e.getMessage());
        }
        notifyLog.record(channelCode, notification.orderNo(), notification.channelNo(),
                notification.amountCents(), "PASS", "PAID", rawBody);
        return new NotifyResult(true, "success");
    }

    /** 改单 + 发币，事务在 OrderTxService 里 */
    private void settle(RechargeOrderEntity order, PayNotification notification, String rawBody) {
        OrderTxService.Outcome outcome = orderTxService.markPaid(order.getId(),
                notification.channelNo(), notification.amountCents());
        if (outcome != OrderTxService.Outcome.PAID) {
            log.info("pay notify for {} resulted in {}", order.getOrderNo(), outcome);
        }
    }

    private RechargeOrderEntity findByOrderNo(String orderNo) {
        return orderMapper.selectOne(new LambdaQueryWrapper<RechargeOrderEntity>()
                .eq(RechargeOrderEntity::getOrderNo, orderNo)
                .last("limit 1"));
    }

    /** 通知处理结果：ack=true 才允许回渠道 success */
    public record NotifyResult(boolean ack, String detail) {
    }

    /** 过期未关就顺手关掉，返回是否真的关了；调用方据此决定要不要回读 */
    private boolean closeIfExpired(RechargeOrderEntity order) {
        if (!Integer.valueOf(RechargeStatus.PENDING).equals(order.getStatus())) {
            return false;
        }
        if (order.getExpireAt() == null || !order.getExpireAt().isBefore(LocalDateTime.now())) {
            return false;
        }
        return orderMapper.closeIfExpired(order.getId()) > 0;
    }

    private RechargeOrderEntity requireOwned(long uid, String orderNo) {
        RechargeOrderEntity order = orderMapper.selectOne(new LambdaQueryWrapper<RechargeOrderEntity>()
                .eq(RechargeOrderEntity::getOrderNo, orderNo)
                .last("limit 1"));
        // 别人的订单当不存在，避免用单号探测
        if (order == null || !Long.valueOf(uid).equals(order.getUid())) {
            throw new BizException(ErrorCode.ORDER_NOT_FOUND);
        }
        return order;
    }

    /** 待支付订单才需要支付参数；渠道没开通或 Mock 渠道返回 null */
    private String payParams(RechargeOrderEntity order) {
        if (!Integer.valueOf(RechargeStatus.PENDING).equals(order.getStatus())) {
            return null;
        }
        PayChannel channel = channels.find(order.getChannel());
        return channel == null ? null : channel.createPayParams(order);
    }

    private OrderResp toResp(RechargeOrderEntity order) {
        return new OrderResp(
                order.getOrderNo(),
                order.getPackageId() == null ? 0 : order.getPackageId(),
                order.getCoins() == null ? 0L : order.getCoins(),
                order.getAmountCents() == null ? 0L : order.getAmountCents(),
                order.getChannel(),
                order.getStatus() == null ? 0 : order.getStatus(),
                props.isMockEnabled() && Integer.valueOf(RechargeStatus.PENDING).equals(order.getStatus()),
                order.getCreatedAt() == null ? 0L
                        : order.getCreatedAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                order.getExpireAt() == null ? null
                        : order.getExpireAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                order.getPaidAt() == null ? null
                        : order.getPaidAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                payParams(order));
    }
}
