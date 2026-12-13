package com.yichen.drama.insight.admin.service;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.mapper.DramaMapper;
import com.yichen.drama.insight.admin.api.FunnelResp;
import com.yichen.drama.insight.admin.api.FunnelStep;
import com.yichen.drama.insight.admin.mapper.FunnelMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 付费墙漏斗（P10-02）。严格口径：第 i 步的人是「前 i 步都做过」的人，
 * 用集合交集算，而不是各步独立计数——后者会把「只解锁过、没看过详情」的人算进最后一步。
 *
 * 充值本身不区分剧，所以最后一步是「解锁成功的人里，区间内付过钱的」，
 * 标签写「充值付费」，不暗示这笔钱一定归因到本剧。
 */
@Service
public class AdminFunnelService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_DAYS = 30;
    /** 与 Mapper 里的 LIMIT 50001 对齐：拿到这么多条就按近似处理。 */
    private static final int UID_CAP = 50_000;

    private final FunnelMapper funnelMapper;
    private final DramaMapper dramaMapper;

    public AdminFunnelService(FunnelMapper funnelMapper, DramaMapper dramaMapper) {
        this.funnelMapper = funnelMapper;
        this.dramaMapper = dramaMapper;
    }

    public FunnelResp load(long dramaId, Integer days) {
        int span = days == null ? 7 : days;
        if (span < 1 || span > MAX_DAYS) {
            throw new BizException(ErrorCode.PARAM_INVALID, "days 需在 1–30 之间");
        }
        if (dramaMapper.selectById(dramaId) == null) {
            throw new BizException(ErrorCode.DRAMA_NOT_FOUND);
        }

        LocalDate today = LocalDate.now(ZONE);
        LocalDateTime from = today.minusDays(span - 1L).atStartOfDay();
        LocalDateTime to = today.plusDays(1).atStartOfDay();

        List<Step> steps = List.of(
                new Step("detail_view", "进入详情页",
                        funnelMapper.detailViewUsers(dramaId, from, to)),
                new Step("play_start", "开始播放", funnelMapper.playUsers(dramaId, from, to)),
                new Step("paywall_show", "看到付费墙",
                        funnelMapper.eventUsers("paywall_show", dramaId, from, to)),
                new Step("unlock_click", "点击解锁",
                        funnelMapper.eventUsers("unlock_click", dramaId, from, to)),
                new Step("unlock_success", "解锁成功", funnelMapper.unlockUsers(dramaId, from, to)),
                new Step("recharge_paid", "充值付费", funnelMapper.paidUsers(from, to)));

        boolean approximate = steps.stream().anyMatch(step -> step.uids().size() > UID_CAP);

        Set<Long> acc = null;
        long prev = 0L;
        List<FunnelStep> result = new ArrayList<>(steps.size());
        for (Step step : steps) {
            Set<Long> current = new HashSet<>(step.uids());
            if (acc == null) {
                acc = current;
            } else {
                acc.retainAll(current);
            }
            long users = acc.size();
            double rate = prev == 0L ? (result.isEmpty() ? 1d : 0d) : ratio(users, prev);
            long lost = Math.max(0L, prev - users);
            result.add(new FunnelStep(step.key(), step.label(), users, rate, lost));
            prev = users;
        }

        return new FunnelResp(span, result.isEmpty() ? 0L : result.get(0).users(), approximate, result);
    }

    private static double ratio(long numerator, long denominator) {
        if (denominator <= 0) {
            return 0d;
        }
        return BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), 3, RoundingMode.HALF_UP)
                .doubleValue();
    }

    private record Step(String key, String label, List<Long> uids) {
    }
}