package com.yichen.drama.wallet.api;

import com.yichen.drama.common.api.Result;
import com.yichen.drama.common.auth.RequireLogin;
import com.yichen.drama.common.auth.UserContext;
import com.yichen.drama.wallet.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 充值订单：下单与查询要登录，渠道回调靠验签放行。 */
@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping("/packages")
    public Result<List<PackageResp>> packages() {
        return Result.ok(orderService.packages());
    }

    @RequireLogin
    @PostMapping
    public Result<OrderResp> create(@Valid @RequestBody CreateOrderReq req) {
        return Result.ok(orderService.create(UserContext.requireUid(), req.packageId()));
    }

    @RequireLogin
    @GetMapping("/{orderNo}")
    public Result<OrderResp> get(@PathVariable String orderNo) {
        return Result.ok(orderService.get(UserContext.requireUid(), orderNo));
    }

    @RequireLogin
    @PostMapping("/{orderNo}/mock-pay")
    public Result<OrderResp> mockPay(@PathVariable String orderNo) {
        return Result.ok(orderService.mockPay(UserContext.requireUid(), orderNo));
    }

    @PostMapping("/callback/{channel}")
    public Result<OrderResp> callback(@PathVariable String channel,
                                      @RequestHeader(value = "X-Yc-Sign", required = false) String sign,
                                      @Valid @RequestBody PayCallbackReq req) {
        return Result.ok(orderService.callback(channel, sign, req));
    }
}
