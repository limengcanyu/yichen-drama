package com.yichen.drama.insight.admin.api;

/** 对账批次行：看「有没有跑、扫了多少、差几条」。 */
public record AdminRunResp(
        long id,
        String bizDate,
        int ordersChecked,
        int flowsChecked,
        int accountsChecked,
        int diffs,
        Long startedAt,
        Long finishedAt) {
}
