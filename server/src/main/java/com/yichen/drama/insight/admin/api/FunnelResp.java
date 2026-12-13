package com.yichen.drama.insight.admin.api;

import java.util.List;

/**
 * 单剧付费墙漏斗。严格口径：第 i 步只统计前 i 步都做过的人。
 * approximate 为 true 表示某一步的 uid 超过上限被截断，数字是下界。
 */
public record FunnelResp(
        int days,
        long users,
        boolean approximate,
        List<FunnelStep> steps) {
}