package com.yichen.drama.common.observe.api;

import com.yichen.drama.common.api.Result;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.common.observe.Alert;
import com.yichen.drama.common.observe.AlertRules;
import com.yichen.drama.common.observe.MetricsSnapshot;
import com.yichen.drama.common.observe.ObserveProperties;
import com.yichen.drama.common.observe.SystemMetricsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/**
 * 运维观测入口。和 /api/v1/system/reconcile 一样用共享密钥守住：
 * 未配置密钥时接口关闭；密钥错误一律 403。
 */
@RestController
@RequestMapping("/api/v1/system/metrics")
public class SystemMetricsController {

    private final SystemMetricsService metricsService;
    private final ObserveProperties props;

    public SystemMetricsController(SystemMetricsService metricsService, ObserveProperties props) {
        this.metricsService = metricsService;
        this.props = props;
    }

    @GetMapping
    public Result<MetricsResp> get(@RequestHeader(value = "X-Yc-Admin-Key", required = false) String key) {
        requireKey(key);
        MetricsSnapshot s = metricsService.snapshot();
        List<Alert> alerts = AlertRules.evaluate(s, props);
        return Result.ok(new MetricsResp(
                s.httpTotal(), s.httpErrors(), s.httpErrorRate(), s.httpSlow(), s.httpWindowMinutes(),
                s.transcodeTotal(), s.transcodeFailed(), s.transcodeFailureRate(), s.transcodeWindowMinutes(),
                s.reconcileDiffs(),
                s.reconcileBizDate() == null ? null : s.reconcileBizDate().toString(),
                s.at().toString(),
                alerts.stream().map(a -> new AlertResp(a.code(), a.level(), a.message())).toList()));
    }

    private void requireKey(String key) {
        String expected = props.getAdminKey();
        if (expected == null || expected.isBlank()) {
            throw new BizException(ErrorCode.ADMIN_FORBIDDEN, "指标接口未开启");
        }
        boolean match = key != null && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), key.getBytes(StandardCharsets.UTF_8));
        if (!match) {
            throw new BizException(ErrorCode.ADMIN_FORBIDDEN, "指标接口密钥错误");
        }
    }

    public record MetricsResp(
            long httpTotal,
            long httpErrors,
            double httpErrorRate,
            long httpSlow,
            int httpWindowMinutes,
            long transcodeTotal,
            long transcodeFailed,
            double transcodeFailureRate,
            int transcodeWindowMinutes,
            Integer reconcileDiffs,
            String reconcileBizDate,
            String at,
            List<AlertResp> alerts) {
    }

    public record AlertResp(String code, String level, String message) {
    }
}