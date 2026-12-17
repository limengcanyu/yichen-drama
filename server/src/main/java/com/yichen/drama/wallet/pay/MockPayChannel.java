package com.yichen.drama.wallet.pay;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.wallet.config.PayProperties;
import com.yichen.drama.wallet.domain.PaySignature;
import com.yichen.drama.wallet.entity.RechargeOrderEntity;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Mock 渠道（P4-02 起就在用）：签名是自造的 HMAC，回调是 JSON 加 {@code X-Yc-Sign} 头。
 * 它的价值是让订单、幂等、发币这条链路在没有商户号时也能被完整测试，协议细节不重要，
 * 所以保持原样搬进来，不借这次抽象顺手改协议。
 */
@Component
public class MockPayChannel implements PayChannel {

    public static final String CODE = "MOCK";

    private final PayProperties props;

    public MockPayChannel(PayProperties props) {
        this.props = props;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public boolean enabled() {
        return props.isMockEnabled();
    }

    /** Mock 不需要支付参数，前端直接调 /orders/{no}/mock-pay */
    @Override
    public String createPayParams(RechargeOrderEntity order) {
        return null;
    }

    @Override
    public PayNotification parseNotify(Map<String, String> params) {
        String orderNo = params.get("orderNo");
        String channelNo = params.get("channelNo");
        String amount = params.get("amountCents");
        String sign = params.get("sign");
        if (orderNo == null || channelNo == null || amount == null) {
            throw new BizException(ErrorCode.PAY_SIGNATURE_INVALID, "回调参数不完整");
        }
        long amountCents;
        try {
            amountCents = Long.parseLong(amount);
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCode.PAY_SIGNATURE_INVALID, "金额格式不正确");
        }
        if (!PaySignature.verify(props.getCallbackSecret(), orderNo, channelNo, amountCents, sign)) {
            throw new BizException(ErrorCode.PAY_SIGNATURE_INVALID);
        }
        return new PayNotification(orderNo, channelNo, amountCents, true, "MOCK_SUCCESS");
    }
}