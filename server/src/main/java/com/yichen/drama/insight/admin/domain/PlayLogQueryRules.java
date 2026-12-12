package com.yichen.drama.insight.admin.domain;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * 播放明细查询的口径：分区表必须带日期范围，范围不能太宽，导出不能太大。
 * 抽成纯函数：接口、导出、前端契约共用同一套阈值。
 */
public final class PlayLogQueryRules {

    /** 与分区表的月粒度匹配：最多跨 3 个月，超过就退回窄一点的窗口 */
    public static final int MAX_RANGE_DAYS = 92;
    public static final int MAX_EXPORT_ROWS = 10_000;
    public static final int DEFAULT_RECENT_DAYS = 7;

    private PlayLogQueryRules() {
    }

    /** 日期必填、顺序正确、跨度不超限；不合法一律 400 10001，文案说清怎么改。 */
    public static void requireRange(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择日期范围");
        }
        if (from.isAfter(to)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "开始日期不能晚于结束日期");
        }
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        if (days > MAX_RANGE_DAYS) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "日期跨度不能超过 " + MAX_RANGE_DAYS + " 天");
        }
    }

    public static void requireExportable(long total) {
        if (total > MAX_EXPORT_ROWS) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "结果超过 " + MAX_EXPORT_ROWS + " 行，请缩小日期范围");
        }
    }
}