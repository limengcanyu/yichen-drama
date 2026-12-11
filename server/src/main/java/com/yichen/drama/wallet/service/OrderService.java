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
import com.yichen.drama.wallet.mapper.RechargeOrderMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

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

    public OrderService(RechargeOrderMapper orderMapper, OrderTxService orderTxService,
                        PayProperties props) {
        this.orderMapper = orderMapper;
        this.orderTxService = orderTxService;
        this.props = props;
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
        LocalDateTime now = LocalDateTime.now();
        RechargeOrderEntity order = new RechargeOrderEntity();
        order.setUid(uid);
        order.setPackageId(pkg.id());
        order.setCoins(pkg.coins());
        order.setAmountCents(pkg.amountCents());
        order.setChannel(props.getChannel());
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

    /** 渠道回调：验签 → 金额校验 → 幂等发币 */
    public OrderResp callback(String channel, String sign, PayCallbackReq req) {
        if (!props.getChannel().equalsIgnoreCase(channel)) {
            throw new BizException(ErrorCode.PAY_CHANNEL_DISABLED);
        }
        if (!PaySignature.verify(props.getCallbackSecret(), req.orderNo(), req.channelNo(),
                req.amountCents(), sign)) {
            throw new BizException(ErrorCode.PAY_SIGNATURE_INVALID);
        }
        RechargeOrderEntity order = orderMapper.selectOne(new LambdaQueryWrapper<RechargeOrderEntity>()
                .eq(RechargeOrderEntity::getOrderNo, req.orderNo())
                .last("limit 1"));
        // 渠道与订单对不上按不存在处理，不泄露订单存在性
        if (order == null || !props.getChannel().equalsIgnoreCase(order.getChannel())) {
            throw new BizException(ErrorCode.ORDER_NOT_FOUND);
        }
        orderTxService.markPaid(order.getId(), req.channelNo(), req.amountCents());
        return toResp(orderMapper.selectById(order.getId()));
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
                        : order.getPaidAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
    }
}
