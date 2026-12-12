package com.yichen.drama.wallet.reconcile.api;

import com.yichen.drama.common.api.Result;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.common.ratelimit.RateLimit;
import com.yichen.drama.wallet.config.ReconcileProperties;
import com.yichen.drama.wallet.reconcile.service.ReconcileService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;

/**
 * 对账补跑入口。后台 RBAC 还没做（P2-05），先用共享密钥守住：
 * 未配置 yichen.drama.reconcile.admin-key 时接口一律 403。
 */
@RestController
@RequestMapping("/api/v1/system/reconcile")
public class ReconcileController {

    private final ReconcileService reconcileService;
    private final ReconcileProperties props;

    public ReconcileController(ReconcileService reconcileService, ReconcileProperties props) {
        this.reconcileService = reconcileService;
        this.props = props;
    }

    /** 补跑会全表扫描，限 2 次/分，防手滑连点与脚本重放 */
    @RateLimit(permits = 2, windowSeconds = 60, name = "reconcile-run")
    @PostMapping("/run")
    public Result<ReconcileSummaryResp> run(
            @RequestHeader(value = "X-Yc-Admin-Key", required = false) String key,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        requireKey(key);
        LocalDate day = date == null ? LocalDate.now().minusDays(1) : date;
        ReconcileService.Summary summary = reconcileService.run(day);
        return Result.ok(new ReconcileSummaryResp(summary.bizDate().toString(), summary.orders(),
                summary.flows(), summary.accounts(), summary.diffs()));
    }

    private void requireKey(String key) {
        String expected = props.getAdminKey();
        if (expected == null || expected.isBlank()) {
            throw new BizException(ErrorCode.PAY_CHANNEL_DISABLED, "对账补跑接口未开启");
        }
        boolean match = key != null && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), key.getBytes(StandardCharsets.UTF_8));
        if (!match) {
            throw new BizException(ErrorCode.PAY_SIGNATURE_INVALID, "补跑密钥错误");
        }
    }
}