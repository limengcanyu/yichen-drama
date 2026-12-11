package com.yichen.drama.insight.admin.service;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.entity.DramaEntity;
import com.yichen.drama.content.mapper.DramaMapper;
import com.yichen.drama.insight.admin.api.DailyPoint;
import com.yichen.drama.insight.admin.api.DashboardResp;
import com.yichen.drama.insight.admin.api.DashboardSummary;
import com.yichen.drama.insight.admin.api.TopDrama;
import com.yichen.drama.insight.admin.mapper.DashboardMapper;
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
 * 数据看板聚合。口径见 docs/design/P5-06 与 P3-07：
 * plays = play_log 会话数（播放次数），episodes = 用户×集去重（播放集数）。
 */
@Service
public class AdminDashboardService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_DAYS = 30;
    private static final int TOP_LIMIT = 5;

    private final DashboardMapper dashboardMapper;
    private final DramaMapper dramaMapper;

    public AdminDashboardService(DashboardMapper dashboardMapper, DramaMapper dramaMapper) {
        this.dashboardMapper = dashboardMapper;
        this.dramaMapper = dramaMapper;
    }

    public DashboardResp load(Integer days) {
        int span = days == null ? 7 : days;
        if (span < 1 || span > MAX_DAYS) {
            throw new BizException(ErrorCode.PARAM_INVALID, "days 需在 1–30 之间");
        }

        LocalDate today = LocalDate.now(ZONE);
        LocalDate first = today.minusDays(span - 1L);
        LocalDateTime from = first.atStartOfDay();
        LocalDateTime to = today.plusDays(1).atStartOfDay();

        Map<LocalDate, long[]> byDay = new HashMap<>();
        for (LocalDate d = first; !d.isAfter(today); d = d.plusDays(1)) {
            // [充值金额, 支付订单, 解锁, 新增用户, 播放次数, 完播, 播放集数]
            byDay.put(d, new long[7]);
        }

        dashboardMapper.revenueByDay(from, to).forEach(row -> {
            long[] cell = byDay.get(row.getDay());
            if (cell != null) {
                cell[0] = nz(row.getAmount());
                cell[1] = nz(row.getCnt());
            }
        });
        dashboardMapper.unlocksByDay(from, to).forEach(row -> {
            long[] cell = byDay.get(row.getDay());
            if (cell != null) {
                cell[2] = nz(row.getCnt());
            }
        });
        dashboardMapper.newUsersByDay(from, to).forEach(row -> {
            long[] cell = byDay.get(row.getDay());
            if (cell != null) {
                cell[3] = nz(row.getCnt());
            }
        });
        dashboardMapper.playsByDay(from, to).forEach(row -> {
            long[] cell = byDay.get(row.getDay());
            if (cell != null) {
                cell[4] = nz(row.getPlays());
                cell[5] = nz(row.getFinishes());
                cell[6] = nz(row.getEpisodes());
            }
        });

        List<DailyPoint> series = new ArrayList<>(span);
        for (Map.Entry<LocalDate, long[]> entry : byDay.entrySet()) {
            long[] c = entry.getValue();
            series.add(new DailyPoint(entry.getKey().toString(), c[0], c[1], c[2], c[3], c[4], c[5],
                    c[6]));
        }
        series.sort((a, b) -> a.date().compareTo(b.date()));

        long[] todayCell = byDay.get(today);
        DashboardSummary summary = new DashboardSummary(today.toString(), todayCell[0], todayCell[1],
                todayCell[2], todayCell[3], todayCell[4], todayCell[5], todayCell[6],
                rate(todayCell[5], todayCell[4]));

        return new DashboardResp(summary, series, topDramas(from, to));
    }

    private List<TopDrama> topDramas(LocalDateTime from, LocalDateTime to) {
        List<DashboardMapper.DramaPlays> plays = dashboardMapper.topDramas(from, to, TOP_LIMIT);
        if (plays.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> unlocks = new HashMap<>();
        dashboardMapper.unlocksByDrama(from, to)
                .forEach(row -> unlocks.put(row.getDramaId(), nz(row.getCnt())));

        List<Long> ids = plays.stream().map(DashboardMapper.DramaPlays::getDramaId).toList();
        Map<Long, String> titles = new HashMap<>();
        dramaMapper.selectBatchIds(ids).forEach(d -> titles.put(d.getId(), d.getTitle()));

        List<TopDrama> list = new ArrayList<>(plays.size());
        for (DashboardMapper.DramaPlays row : plays) {
            long id = row.getDramaId() == null ? 0L : row.getDramaId();
            String title = titles.getOrDefault(id, "剧 #" + id);
            list.add(new TopDrama(id, title, nz(row.getPlays()), nz(row.getFinishes()),
                    nz(row.getEpisodes()), unlocks.getOrDefault(id, 0L)));
        }
        list.sort((a, b) -> {
            if (a.plays() != b.plays()) return Long.compare(b.plays(), a.plays());
            if (a.unlocks() != b.unlocks()) return Long.compare(b.unlocks(), a.unlocks());
            return Long.compare(a.dramaId(), b.dramaId());
        });
        return list.size() > TOP_LIMIT ? list.subList(0, TOP_LIMIT) : list;
    }

    /** 完播率：播放为 0 时给 0，否则三位小数。 */
    private static double rate(long finishes, long plays) {
        if (plays <= 0) {
            return 0d;
        }
        return BigDecimal.valueOf(finishes)
                .divide(BigDecimal.valueOf(plays), 3, RoundingMode.HALF_UP)
                .doubleValue();
    }

    private static long nz(Long value) {
        return value == null ? 0L : value;
    }
}