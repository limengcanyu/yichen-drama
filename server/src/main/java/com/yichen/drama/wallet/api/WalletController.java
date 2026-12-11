package com.yichen.drama.wallet.api;

import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.api.Result;
import com.yichen.drama.common.auth.RequireLogin;
import com.yichen.drama.common.auth.UserContext;
import com.yichen.drama.content.api.PageParams;
import com.yichen.drama.wallet.service.UnlockService;
import com.yichen.drama.wallet.service.WalletService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 金币账户、流水与解锁，全部需要登录。 */
@RestController
@RequestMapping("/api/v1/wallet")
public class WalletController {

    private final WalletService walletService;
    private final UnlockService unlockService;

    public WalletController(WalletService walletService, UnlockService unlockService) {
        this.walletService = walletService;
        this.unlockService = unlockService;
    }

    @RequireLogin
    @GetMapping("/account")
    public Result<AccountResp> account() {
        return Result.ok(walletService.account(UserContext.requireUid()));
    }

    @RequireLogin
    @GetMapping("/flows")
    public Result<PageResult<FlowItemResp>> flows(@RequestParam(required = false) Integer page,
                                                  @RequestParam(required = false) Integer size) {
        return Result.ok(walletService.flows(UserContext.requireUid(), PageParams.of(page, size, null)));
    }

    @RequireLogin
    @PostMapping("/unlock")
    public Result<UnlockResp> unlock(@Valid @RequestBody UnlockReq req) {
        return Result.ok(unlockService.unlock(UserContext.requireUid(), req.dramaId(), req.episodeNo()));
    }
}
