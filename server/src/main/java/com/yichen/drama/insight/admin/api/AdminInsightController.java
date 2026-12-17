package com.yichen.drama.insight.admin.api;

import com.yichen.drama.admin.domain.AdminCapability;
import com.yichen.drama.admin.domain.AdminGuard;
import com.yichen.drama.admin.service.AdminUserPhoneService;
import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.api.Result;
import com.yichen.drama.insight.admin.api.AdminPlayLogResp;
import com.yichen.drama.insight.admin.service.AdminCollectionInsightService;
import com.yichen.drama.insight.admin.service.AdminDashboardService;
import com.yichen.drama.insight.admin.service.AdminDramaInsightService;
import com.yichen.drama.insight.admin.service.AdminFunnelService;
import com.yichen.drama.insight.admin.service.AdminInsightService;
import com.yichen.drama.insight.admin.service.AdminPlayLogQueryService;
import com.yichen.drama.insight.admin.service.AdminSegmentMemberService;
import com.yichen.drama.insight.admin.service.AdminSegmentService;
import com.yichen.drama.media.playback.service.PlayLogArchiveService;
import com.yichen.drama.media.playback.service.PlayLogPartitionService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/** 运营只读查询：订单 / 金币流水 / 对账差异与批次。登录后台即可访问，不含任何写操作。 */
@RestController
@RequestMapping("/api/v1/admin")
public class AdminInsightController {

    private final AdminInsightService insightService;
    private final AdminDashboardService dashboardService;
    private final AdminDramaInsightService dramaInsightService;
    private final AdminFunnelService funnelService;
    private final AdminCollectionInsightService collectionInsightService;
    private final AdminPlayLogQueryService playLogQueryService;
    private final AdminSegmentService segmentService;
    private final AdminSegmentMemberService segmentMemberService;
    private final AdminUserPhoneService userPhoneService;
    private final PlayLogPartitionService partitionService;
    private final PlayLogArchiveService archiveService;

    public AdminInsightController(AdminInsightService insightService, AdminDashboardService dashboardService,
                                  AdminDramaInsightService dramaInsightService,
                                  AdminFunnelService funnelService,
                                  AdminCollectionInsightService collectionInsightService,
                                  AdminPlayLogQueryService playLogQueryService,
                                  AdminSegmentService segmentService,
                                  AdminSegmentMemberService segmentMemberService,
                                  AdminUserPhoneService userPhoneService,
                                  PlayLogPartitionService partitionService,
                                  PlayLogArchiveService archiveService) {
        this.insightService = insightService;
        this.dashboardService = dashboardService;
        this.dramaInsightService = dramaInsightService;
        this.funnelService = funnelService;
        this.collectionInsightService = collectionInsightService;
        this.playLogQueryService = playLogQueryService;
        this.segmentService = segmentService;
        this.segmentMemberService = segmentMemberService;
        this.userPhoneService = userPhoneService;
        this.partitionService = partitionService;
        this.archiveService = archiveService;
    }

    @GetMapping("/dashboard")
    public Result<DashboardResp> dashboard(@RequestParam(required = false) Integer days) {
        return Result.ok(dashboardService.load(days));
    }

    /** 单剧洞察：区间概览 + 每日趋势 + 分集到达率。只读，登录后台即可。 */
    @GetMapping("/dramas/{id}/insight")
    public Result<DramaInsightResp> dramaInsight(@PathVariable long id,
                                                 @RequestParam(required = false) Integer days) {
        return Result.ok(dramaInsightService.load(id, days));
    }

    /** 专题效果一览（P16-02）：所有专题按区间聚合，含草稿，按进入次数倒序。 */
    @GetMapping("/collections/insight")
    public Result<List<CollectionOverviewResp>> collectionOverview(@RequestParam(required = false) Integer days) {
        return Result.ok(collectionInsightService.overview(days));
    }

    /** 单个专题效果：曝光 → 进入 → 点剧 → 播放，弱归因口径见 P16-02。 */
    @GetMapping("/collections/{id}/insight")
    public Result<CollectionInsightResp> collectionInsight(@PathVariable long id,
                                                           @RequestParam(required = false) Integer days) {
        return Result.ok(collectionInsightService.load(id, days));
    }

    /** 单剧付费墙漏斗：严格交集口径，见 P10-02。 */
    @GetMapping("/dramas/{id}/funnel")
    public Result<FunnelResp> funnel(@PathVariable long id,
                                     @RequestParam(required = false) Integer days) {
        return Result.ok(funnelService.load(id, days));
    }

    /** 用户分群：days 缺省 0 = 全站累计，1–365 = 近 N 天，见 P10-03 / P12-01。只读，登录后台即可。 */
    @GetMapping("/users/segments")
    public Result<SegmentsResp> segments(@RequestParam(required = false) Integer days) {
        return Result.ok(segmentService.load(days));
    }

    /** 分群名单：只回脱敏手机号，见 P12-02。只读，登录后台即可。 */
    @GetMapping("/users/segments/members")
    public Result<PageResult<SegmentMember>> segmentMembers(
            @RequestParam String segment,
            @RequestParam(required = false) Integer days,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return Result.ok(segmentMemberService.load(segment, days, page, size));
    }

    /** 完整手机号：仅超管，每次查看写审计，见 P12-02。 */
    @GetMapping("/users/{uid}/phone")
    public Result<UserPhoneResp> userPhone(@PathVariable long uid) {
        return Result.ok(userPhoneService.reveal(uid));
    }

    /** 分区状态：只读，不触发 DDL，运营也能看。 */
    @GetMapping("/play-log/partitions")
    public Result<AdminPartitionResp> partitionStatus() {
        return Result.ok(AdminPartitionResp.from(partitionService.status()));
    }

    /** 最近归档记录（P19-02）：运营也能看，判断「历史还在不在」 */
    @GetMapping("/play-log/archives")
    public Result<List<AdminArchiveResp>> archiveList(
            @RequestParam(defaultValue = "20") int limit) {
        return Result.ok(AdminArchiveResp.from(archiveService.recent(limit)));
    }

    /** 立即补分区 / 删过期分区：跑 DDL，只给超管。 */
    @PostMapping("/play-log/partitions/repair")
    public Result<AdminPartitionResp> repairPartitions() {
        AdminGuard.require(AdminCapability.PARTITION_MAINTAIN);
        return Result.ok(AdminPartitionResp.from(partitionService.maintain()));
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

    @GetMapping("/play-logs")
    public Result<PageResult<AdminPlayLogResp>> playLogs(
            @RequestParam(required = false) Long dramaId,
            @RequestParam(required = false) Long uid,
            @RequestParam(required = false) Integer finished,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return Result.ok(playLogQueryService.list(dramaId, uid, finished, dateFrom, dateTo, page, size));
    }

    /** CSV 导出：同步生成，最多 1 万行，超限直接 400，不给半份文件。 */
    @GetMapping("/play-logs/export")
    public ResponseEntity<byte[]> exportPlayLogs(
            @RequestParam(required = false) Long dramaId,
            @RequestParam(required = false) Long uid,
            @RequestParam(required = false) Integer finished,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo) {
        AdminPlayLogQueryService.ExportFile file = playLogQueryService.export(dramaId, uid, finished, dateFrom, dateTo);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "csv", StandardCharsets.UTF_8));
        headers.setContentDisposition(ContentDisposition.attachment().filename(file.filename()).build());
        return ResponseEntity.ok().headers(headers).body(file.body());
    }
}
