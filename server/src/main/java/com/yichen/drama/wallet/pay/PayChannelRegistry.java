package com.yichen.drama.wallet.pay;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 渠道注册表（P19-03）：code → 实现。未知或未开通都按 40006 处理，调用方不用到处判空。 */
@Component
public class PayChannelRegistry {

    private final Map<String, PayChannel> channels = new HashMap<>();

    public PayChannelRegistry(List<PayChannel> all) {
        for (PayChannel channel : all) {
            channels.put(channel.code().toUpperCase(), channel);
        }
    }

    /** 取一个「存在且已开通」的渠道，否则抛 40006 */
    public PayChannel require(String code) {
        PayChannel channel = channels.get(code == null ? "" : code.trim().toUpperCase());
        if (channel == null || !channel.enabled()) {
            throw new BizException(ErrorCode.PAY_CHANNEL_DISABLED);
        }
        return channel;
    }

    /** 存在即可，不判断开关（用于「已下单渠道后来被关掉」的迟到回调） */
    public PayChannel find(String code) {
        return channels.get(code == null ? "" : code.trim().toUpperCase());
    }
}