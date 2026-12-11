package com.yichen.drama.insight.admin.api;

import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.api.Result;
import com.yichen.drama.insight.admin.service.AdminDashboardService;
import com.yichen.drama.insight.admin.service.AdminInsightService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** 运营只读查询：订单 / 金币流水 / 对账差异与批次。登录后台即可访问，不含任何写操作。 */
@RestController
@RequestMapping("/api/v1/admin")
public class AdminInsightController {

    private final AdminInsightService insightService;
    private final AdminDashboardService dashboardService;

    public AdminInsightController(AdminInsightService insightService, AdminDashboardService dashboardService) {
        this.insightService = insightService;
        this.dashboardService = dashboardService;
    }

    @GetMapping("/dashboard")
    public Result<DashboardResp> dashboard(@RequestParam(required = false) Integer days) {
        return Result.ok(dashboardService.load(days));
    }

    @GetMapping("/orders")
    public Result<PageResult<AdminOrderResp>> orders(
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return Result.ok(insightService.listOrders(status, channel, keyword, dateFrom, dateTo, page, size));
    }

    @GetMapping("/coin-flows")
    public Result<PageResult<AdminFlowResp>> flows(
            @RequestParam(required = false) Long uid,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return Result.ok(insightService.listFlows(uid, bizType, dateFrom, dateTo, page, size));
    }

    @GetMapping("/reconcile/diffs")
    public Result<PageResult<AdminDiffResp>> diffs(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate bizDate,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return Result.ok(insightService.listDiffs(bizDate, status, type, page, size));
    }

    @GetMapping("/reconcile/runs")
    public Result<List<AdminRunResp>> runs(@RequestParam(required = false) Integer limit) {
        return Result.ok(insightService.recentRuns(limit));
    }
}
