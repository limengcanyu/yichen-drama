package com.yichen.drama.wallet.pay;

import com.yichen.drama.wallet.entity.RechargeOrderEntity;

import java.util.Map;

/**
 * 支付渠道适配层（P19-03）。
 *
 * <p>只抽两件事：下单时要给客户端什么、渠道异步通知怎么解读。退款、查单这类能力等有真实商户号再加，
 * 否则接口会长满没有实现的空方法。
 */
public interface PayChannel {

    /** 渠道码，落库到 recharge_order.channel，回调路径也用它 */
    String code();

    /** 是否可用；关闭的渠道下单会被拒、通知入口回 failure */
    boolean enabled();

    /**
     * 下单后给客户端的支付参数（支付宝是 orderString，Mock 不需要），
     * 不可用或不需要时返回 null。
     */
    String createPayParams(RechargeOrderEntity order);

    /**
     * 解析并验签渠道通知。验签通过返回解析结果，失败抛
     * {@link com.yichen.drama.common.error.ErrorCode#PAY_SIGNATURE_INVALID}。
     */
    PayNotification parseNotify(Map<String, String> params);
}