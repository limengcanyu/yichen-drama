package com.yichen.drama.wallet.api;

import com.yichen.drama.wallet.pay.AlipayPayChannel;
import com.yichen.drama.wallet.service.OrderService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.stream.Collectors;

/**
 * 支付宝异步通知（P19-03）。
 *
 * <p>支付宝只认纯文本 {@code success}：回别的（包括 JSON）都会按失败重试 8 次。
 * 所以这里和 {@code /callback/{channel}} 分开写——两种协议不能塞进一个方法。
 */
@RestController
@RequestMapping("/api/v1/orders")
public class AlipayNotifyController {

    private final OrderService orderService;

    public AlipayNotifyController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping(value = "/notify/alipay", produces = MediaType.TEXT_PLAIN_VALUE)
    public String notify(@RequestParam Map<String, String> params) {
        // 原始报文已由 Spring 解码，这里按 k=v& 重新拼一份留痕（顺序可能与原文不同，内容完整）
        String raw = params.entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining("&"));
        OrderService.NotifyResult result = orderService.notify(AlipayPayChannel.CODE, params, raw);
        return result.ack() ? "success" : "failure";
    }
}