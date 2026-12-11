package com.yichen.drama.insight.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yichen.drama.auth.domain.PhoneNumbers;
import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.insight.admin.api.AdminDiffResp;
import com.yichen.drama.insight.admin.api.AdminFlowResp;
import com.yichen.drama.insight.admin.api.AdminOrderResp;
import com.yichen.drama.insight.admin.api.AdminRunResp;
import com.yichen.drama.user.entity.AppUserEntity;
import com.yichen.drama.user.mapper.AppUserMapper;
import com.yichen.drama.wallet.entity.CoinFlowEntity;
import com.yichen.drama.wallet.entity.RechargeOrderEntity;
import com.yichen.drama.wallet.mapper.CoinFlowMapper;
import com.yichen.drama.wallet.mapper.RechargeOrderMapper;
import com.yichen.drama.wallet.reconcile.domain.ReconcileType;
import com.yichen.drama.wallet.reconcile.entity.ReconcileDiffEntity;
import com.yichen.drama.wallet.reconcile.entity.ReconcileRunEntity;
import com.yichen.drama.wallet.reconcile.mapper.ReconcileDiffMapper;
import com.yichen.drama.wallet.reconcile.mapper.ReconcileRunMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 运营只读查询：订单、金币流水、对账差异与批次。
 * 全部只读，不提供任何改账入口；手机号统一脱敏，后台也不返回全号。
 */
@Service
public class AdminInsightService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_SIZE = 100;
    private static final int MAX_RUNS = 30;

    private final RechargeOrderMapper orderMapper;
    private final CoinFlowMapper flowMapper;
    private final ReconcileDiffMapper diffMapper;
    private final ReconcileRunMapper runMapper;
    private final AppUserMapper userMapper;

    public AdminInsightService(RechargeOrderMapper orderMapper, CoinFlowMapper flowMapper,
                               ReconcileDiffMapper diffMapper, ReconcileRunMapper runMapper,
                               AppUserMapper userMapper) {
        this.orderMapper = orderMapper;
        this.flowMapper = flowMapper;
        this.diffMapper = diffMapper;
        this.runMapper = runMapper;
        this.userMapper = userMapper;
    }

    public PageResult<AdminOrderResp> listOrders(Integer status, String channel, String keyword,
                                                 LocalDate dateFrom, LocalDate dateTo, int page, int size) {
        checkPage(page, size);
        LambdaQueryWrapper<RechargeOrderEntity> query = new LambdaQueryWrapper<>();
        if (status != null) {
            query.eq(RechargeOrderEntity::getStatus, status);
        }
        if (channel != null && !channel.isBlank()) {
            query.eq(RechargeOrderEntity::getChannel, channel.trim().toUpperCase());
        }
        String kw = keyword == null ? null : keyword.trim();
        if (kw != null && !kw.isEmpty()) {
            if (kw.matches("\\d{1,18}")) {
                // 纯数字：运营手里可能只有 uid，订单号也允许纯数字，两个条件都要覆盖
                long uid = Long.parseLong(kw);
                query.and(w -> w.eq(RechargeOrderEntity::getUid, uid).or().like(RechargeOrderEntity::getOrderNo, kw));
            } else {
                query.like(RechargeOrderEntity::getOrderNo, kw);
            }
        }
        applyCreatedRange(query, RechargeOrderEntity::getCreatedAt, dateFrom, dateTo);
        query.orderByDesc(RechargeOrderEntity::getId);

        Page<RechargeOrderEntity> result = orderMapper.selectPage(Page.of(page, size), query);
        Map<Long, String> phones = phonesOf(result.getRecords().stream()
                .map(RechargeOrderEntity::getUid).filter(Objects::nonNull).toList());
        List<AdminOrderResp> list = result.getRecords().stream()
                .map(o -> new AdminOrderResp(o.getId(), o.getOrderNo(), o.getUid(),
                        phones.get(o.getUid()), o.getPackageId(), nz(o.getCoins()), nz(o.getAmountCents()),
                        o.getChannel(), o.getChannelNo(), nz(o.getStatus()), ms(o.getCreatedAt()), ms(o.getPaidAt())))
                .toList();
        return PageResult.of(list, result.getTotal(), page, size);
    }

    public PageResult<AdminFlowResp> listFlows(Long uid, String bizType, LocalDate dateFrom, LocalDate dateTo,
                                               int page, int size) {
        checkPage(page, size);
        LambdaQueryWrapper<CoinFlowEntity> query = new LambdaQueryWrapper<>();
        if (uid != null) {
            query.eq(CoinFlowEntity::getUid, uid);
        }
        if (bizType != null && !bizType.isBlank()) {
            query.eq(CoinFlowEntity::getBizType, bizType.trim().toUpperCase());
        }
        applyCreatedRange(query, CoinFlowEntity::getCreatedAt, dateFrom, dateTo);
        query.orderByDesc(CoinFlowEntity::getId);

        Page<CoinFlowEntity> result = flowMapper.selectPage(Page.of(page, size), query);
        Map<Long, String> phones = phonesOf(result.getRecords().stream()
                .map(CoinFlowEntity::getUid).filter(Objects::nonNull).toList());
        List<AdminFlowResp> list = result.getRecords().stream()
                .map(f -> new AdminFlowResp(f.getId(), f.getUid(), phones.get(f.getUid()), f.getBizType(),
                        f.getBizId(), nz(f.getAmount()), nz(f.getBalanceAfter()), f.getRemark(),
                        ms(f.getCreatedAt())))
                .toList();
        return PageResult.of(list, result.getTotal(), page, size);
    }

    public PageResult<AdminDiffResp> listDiffs(LocalDate bizDate, Integer status, String type,
                                               int page, int size) {
        checkPage(page, size);
        LambdaQueryWrapper<ReconcileDiffEntity> query = new LambdaQueryWrapper<>();
        if (bizDate != null) {
            query.eq(ReconcileDiffEntity::getBizDate, bizDate);
        }
        if (status != null) {
            query.eq(ReconcileDiffEntity::getStatus, status);
        }
        if (type != null && !type.isBlank()) {
            query.eq(ReconcileDiffEntity::getDiffType, type.trim().toUpperCase());
        }
        query.orderByDesc(ReconcileDiffEntity::getBizDate).orderByDesc(ReconcileDiffEntity::getId);

        Page<ReconcileDiffEntity> result = diffMapper.selectPage(Page.of(page, size), query);
        Map<Long, String> phones = phonesOf(result.getRecords().stream()
                .map(ReconcileDiffEntity::getUid).filter(Objects::nonNull).toList());
        List<AdminDiffResp> list = result.getRecords().stream()
                .map(d -> new AdminDiffResp(d.getId(), str(d.getBizDate()), d.getDiffType(),
                        typeLabel(d.getDiffType()), d.getRefKey(), d.getUid(), phones.get(d.getUid()),
                        d.getExpected(), d.getActual(), d.getDetail(), nz(d.getStatus()), ms(d.getUpdatedAt())))
                .toList();
        return PageResult.of(list, result.getTotal(), page, size);
    }

    public List<AdminRunResp> recentRuns(Integer limit) {
        int size = limit == null || limit <= 0 ? 10 : Math.min(limit, MAX_RUNS);
        List<ReconcileRunEntity> runs = runMapper.selectList(new LambdaQueryWrapper<ReconcileRunEntity>()
                .orderByDesc(ReconcileRunEntity::getBizDate)
                .last("LIMIT " + size));
        return runs.stream()
                .map(r -> new AdminRunResp(r.getId(), str(r.getBizDate()), nz(r.getOrdersChecked()),
                        nz(r.getFlowsChecked()), nz(r.getAccountsChecked()), nz(r.getDiffs()),
                        ms(r.getStartedAt()), ms(r.getFinishedAt())))
                .toList();
    }

    /** 批量取脱敏手机号，避免逐行查库。 */
    private Map<Long, String> phonesOf(List<Long> uids) {
        List<Long> distinct = uids.stream().filter(Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            return Collections.emptyMap();
        }
        return userMapper.selectList(new LambdaQueryWrapper<AppUserEntity>()
                        .select(AppUserEntity::getId, AppUserEntity::getPhone)
                        .in(AppUserEntity::getId, distinct))
                .stream()
                .collect(Collectors.toMap(AppUserEntity::getId, u -> PhoneNumbers.mask(u.getPhone()), (a, b) -> a));
    }

    private <T> void applyCreatedRange(LambdaQueryWrapper<T> query,
                                       com.baomidou.mybatisplus.core.toolkit.support.SFunction<T, LocalDateTime> column,
                                       LocalDate from, LocalDate to) {
        if (from != null) {
            query.ge(column, from.atStartOfDay());
        }
        if (to != null) {
            query.lt(column, to.plusDays(1).atStartOfDay());
        }
    }

    private static void checkPage(int page, int size) {
        if (page < 1 || size < 1 || size > MAX_SIZE) {
            throw new BizException(ErrorCode.PARAM_INVALID, "分页参数不合法");
        }
    }

    private static String typeLabel(String diffType) {
        for (ReconcileType type : ReconcileType.values()) {
            if (type.name().equals(diffType)) {
                return type.label();
            }
        }
        return diffType;
    }

    private static long nz(Long value) {
        return value == null ? 0L : value;
    }

    private static int nz(Integer value) {
        return value == null ? 0 : value;
    }

    private static Long ms(LocalDateTime time) {
        return time == null ? null : time.atZone(ZONE).toInstant().toEpochMilli();
    }

    private static String str(LocalDate date) {
        return date == null ? null : date.toString();
    }
}