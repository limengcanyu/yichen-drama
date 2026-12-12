package com.yichen.drama.common.observe;

import java.util.ArrayList;
import java.util.List;

/**
 * 三条告警规则，纯函数，不碰 IO，好测。
 * 判定前先看样本量：刚上线的服务一小时只有 3 个请求，1 个失败就是 33%，这种不该吵醒人。
 */
public final class AlertRules {

    public static final String CODE_HTTP_5XX = "HTTP_5XX_RATE";
    public static final String CODE_TRANSCODE = "TRANSCODE_FAILURE_RATE";
    public static final String CODE_RECONCILE = "RECONCILE_DIFF";

    private AlertRules() {
    }

    public static List<Alert> evaluate(MetricsSnapshot s, ObserveProperties p) {
        List<Alert> alerts = new ArrayList<>(3);

        if (s.httpTotal() >= p.getHttpMinSample() && s.httpErrorRate() > p.getHttpErrorRateThreshold()) {
            alerts.add(Alert.of(CODE_HTTP_5XX, Alert.LEVEL_CRITICAL,
                    "近 %d 分钟 5xx 率 %.2f%%（%d/%d），阈值 %.2f%%"
                            .formatted(s.httpWindowMinutes(), s.httpErrorRate() * 100,
                                    s.httpErrors(), s.httpTotal(), p.getHttpErrorRateThreshold() * 100)));
        }

        if (s.transcodeTotal() >= p.getTranscodeMinSample()
                && s.transcodeFailureRate() > p.getTranscodeFailureRateThreshold()) {
            alerts.add(Alert.of(CODE_TRANSCODE, Alert.LEVEL_WARN,
                    "近 %d 分钟转码失败率 %.2f%%（%d/%d），阈值 %.2f%%"
                            .formatted(s.transcodeWindowMinutes(), s.transcodeFailureRate() * 100,
                                    s.transcodeFailed(), s.transcodeTotal(),
                                    p.getTranscodeFailureRateThreshold() * 100)));
        }

        if (s.reconcileDiffs() != null && s.reconcileDiffs() > 0) {
            alerts.add(Alert.of(CODE_RECONCILE, Alert.LEVEL_CRITICAL,
                    "最近一次对账（%s）发现 %d 条差异，需人工核对"
                            .formatted(s.reconcileBizDate(), s.reconcileDiffs())));
        }

        return alerts;
    }
}