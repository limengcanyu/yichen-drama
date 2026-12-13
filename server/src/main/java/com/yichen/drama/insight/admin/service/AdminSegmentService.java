package com.yichen.drama.insight.admin.service;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.insight.admin.api.SegmentBehavior;
import com.yichen.drama.insight.admin.api.SegmentSummary;
import com.yichen.drama.insight.admin.api.SegmentTier;
import com.yichen.drama.insight.admin.api.SegmentsResp;
import com.yichen.drama.insight.admin.mapper.SegmentMapper;
import com.yichen.drama.insight.admin.mapper.SegmentMapper.BucketRow;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 用户分群（P10-03），P12-01 起带时间维度。
 *
 * <p>两种口径：days = 0（缺省）走全站累计，保持老行为；days = 1–365 走窗口口径，
 * 只统计窗口内的注册、播放、解锁、支付。SQL 只返回有人的桶，这里按固定顺序补齐 5 段，
 * 保证前端不用判断「这一段今天没有人」的情况。
 *
 * <p>占比与均值都在这里做二次舍入：SQL 给的是整数人数与分，舍入只发生一次，
 * 避免前后端各舍一次导致「加起来是 99.9%」的观感问题（文档里已写明不做强制对齐到 100%）。
 */
@Service
public class AdminSegmentService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    /** 上限 365 天：分群是聚合查询，再长的窗口实时扫库不划算，真要看得做汇总表。 */
    private static final int MAX_DAYS = 365;

    private static final List<Meta> TIERS = List.of(
            new Meta("free", "未付费"),
            new Meta("t1", "1–9.99 元"),
            new Meta("t2", "10–49.99 元"),
            new Meta("t3", "50–99.99 元"),
            new Meta("t4", "100 元+"));

    private static final List<Meta> BEHAVIORS = List.of(
            new Meta("silent", "沉默（没看也没充）"),
            new Meta("free_viewer", "只看不付"),
            new Meta("topup_idle", "充值未消费"),
            new Meta("light_payer", "轻度付费（1–2 集）"),
            new Meta("heavy_payer", "重度付费（3 集+）"));

    private final SegmentMapper segmentMapper;

    public AdminSegmentService(SegmentMapper segmentMapper) {
        this.segmentMapper = segmentMapper;
    }

    public SegmentsResp load(Integer days) {
        int span = days == null ? 0 : days;
        if (span < 0 || span > MAX_DAYS) {
            throw new BizException(ErrorCode.PARAM_INVALID, "days 需在 0–365 之间");
        }
        if (span == 0) {
            return build(0, segmentMapper.tiers(), segmentMapper.behaviors(), null, null);
        }

        LocalDate today = LocalDate.now(ZONE);
        LocalDateTime from = today.minusDays(span - 1L).atStartOfDay();
        LocalDateTime to = today.plusDays(1).atStartOfDay();
        return build(span,
                segmentMapper.windowTiers(from, to),
                segmentMapper.windowBehaviors(from, to),
                segmentMapper.newUsers(from, to),
                segmentMapper.firstPayers(from, to));
    }

    /**
     * @param newUsersOverride     窗口内注册数；累计口径传 null，按 D-08 取全量 users
     * @param firstPayersOverride  窗口内首次付费人数；累计口径传 null，按 D-08 取 payers
     */
    private SegmentsResp build(int windowDays, List<BucketRow> tierRowList, List<BucketRow> behaviorRowList,
                               Long newUsersOverride, Long firstPayersOverride) {
        Map<String, BucketRow> tierRows = index(tierRowList);
        Map<String, BucketRow> behaviorRows = index(behaviorRowList);

        long totalUsers = tierRows.values().stream().mapToLong(row -> nz(row.getUsers())).sum();
        long totalCents = tierRows.values().stream().mapToLong(row -> nz(row.getCents())).sum();
        long totalUnlocks = tierRows.values().stream().mapToLong(row -> nz(row.getUnlocks())).sum();
        long freeUsers = nz(pick(tierRows, "free").getUsers());
        long payers = Math.max(0L, totalUsers - freeUsers);
        long newUsers = newUsersOverride == null ? totalUsers : Math.max(0L, newUsersOverride);
        long firstPayers = firstPayersOverride == null ? payers : Math.max(0L, firstPayersOverride);

        List<SegmentTier> tiers = new ArrayList<>(TIERS.size());
        for (Meta meta : TIERS) {
            BucketRow row = pick(tierRows, meta.key());
            long users = nz(row.getUsers());
            long cents = nz(row.getCents());
            tiers.add(new SegmentTier(meta.key(), meta.label(), users,
                    ratio(users, totalUsers), cents, ratio(cents, totalCents),
                    average(nz(row.getUnlocks()), users)));
        }

        List<SegmentBehavior> behaviors = new ArrayList<>(BEHAVIORS.size());
        for (Meta meta : BEHAVIORS) {
            BucketRow row = pick(behaviorRows, meta.key());
            long users = nz(row.getUsers());
            behaviors.add(new SegmentBehavior(meta.key(), meta.label(), users,
                    ratio(users, totalUsers), nz(row.getCents()),
                    average(nz(row.getUnlocks()), users)));
        }

        SegmentSummary summary = new SegmentSummary(
                windowDays, totalUsers, payers, ratio(payers, totalUsers), totalCents,
                divide(totalCents, totalUsers), divide(totalCents, payers),
                average(totalUnlocks, totalUsers), newUsers, firstPayers, ratio(firstPayers, payers));

        return new SegmentsResp(summary, tiers, behaviors);
    }

    private static Map<String, BucketRow> index(List<BucketRow> rows) {
        Map<String, BucketRow> map = new HashMap<>();
        for (BucketRow row : rows) {
            map.put(row.getBucket(), row);
        }
        return map;
    }

    private static BucketRow pick(Map<String, BucketRow> rows, String key) {
        BucketRow row = rows.get(key);
        if (row == null) {
            row = new BucketRow();
            row.setUsers(0L);
            row.setCents(0L);
            row.setUnlocks(0L);
        }
        return row;
    }

    private static long nz(Long value) {
        return value == null ? 0L : value;
    }

    /** 占比，三位小数；分母 0 时返回 0 而不是 NaN。 */
    private static double ratio(long numerator, long denominator) {
        if (denominator <= 0) {
            return 0d;
        }
        return BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), 3, RoundingMode.HALF_UP)
                .doubleValue();
    }

    /** 人均值，两位小数；人数 0 时返回 0。 */
    private static double average(long total, long users) {
        if (users <= 0) {
            return 0d;
        }
        return BigDecimal.valueOf(total)
                .divide(BigDecimal.valueOf(users), 2, RoundingMode.HALF_UP)
                .doubleValue();
    }

    /** 金额均值取整到「分」，不输出小数金额。 */
    private static long divide(long total, long count) {
        if (count <= 0) {
            return 0L;
        }
        return BigDecimal.valueOf(total)
                .divide(BigDecimal.valueOf(count), 0, RoundingMode.HALF_UP)
                .longValue();
    }

    private record Meta(String key, String label) {
    }
}