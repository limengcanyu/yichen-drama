package com.yichen.drama.insight.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.entity.DramaEntity;
import com.yichen.drama.content.entity.EpisodeEntity;
import com.yichen.drama.content.mapper.DramaMapper;
import com.yichen.drama.content.mapper.EpisodeMapper;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.insight.admin.api.DramaDailyPoint;
import com.yichen.drama.insight.admin.api.DramaInsightResp;
import com.yichen.drama.insight.admin.api.DramaInsightSummary;
import com.yichen.drama.insight.admin.api.EpisodeInsight;
import com.yichen.drama.insight.admin.mapper.DramaInsightMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 单剧洞察（P10-01）。三个口径要点：
 * 1. 到达率用去重人数，不用播放次数；
 * 2. 分母是区间内看过第 1 集的人，所以文案必须写「近 N 天」；
 * 3. 分集以 episode 表为准补 0，只列有播放记录的集会漏掉「这集没人看」这个信号。
 */
@Service
public class AdminDramaInsightService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_DAYS = 30;
    private static final Duration COVER_TTL = Duration.ofMinutes(15);

    private final DramaInsightMapper insightMapper;
    private final DramaMapper dramaMapper;
    private final EpisodeMapper episodeMapper;
    private final ObjectStorage storage;

    public AdminDramaInsightService(DramaInsightMapper insightMapper, DramaMapper dramaMapper,
                                    EpisodeMapper episodeMapper, ObjectStorage storage) {
        this.insightMapper = insightMapper;
        this.dramaMapper = dramaMapper;
        this.episodeMapper = episodeMapper;
        this.storage = storage;
    }

    public DramaInsightResp load(long dramaId, Integer days) {
        int span = days == null ? 7 : days;
        if (span < 1 || span > MAX_DAYS) {
            throw new BizException(ErrorCode.PARAM_INVALID, "days 需在 1–30 之间");
        }

        DramaEntity drama = dramaMapper.selectById(dramaId);
        if (drama == null) {
            throw new BizException(ErrorCode.DRAMA_NOT_FOUND);
        }

        LocalDate today = LocalDate.now(ZONE);
        LocalDate first = today.minusDays(span - 1L);
        LocalDateTime from = first.atStartOfDay();
        LocalDateTime to = today.plusDays(1).atStartOfDay();

        List<EpisodeEntity> episodeList = episodeMapper.selectList(
                new LambdaQueryWrapper<EpisodeEntity>()
                        .eq(EpisodeEntity::getDramaId, dramaId)
                        .orderByAsc(EpisodeEntity::getNo));

        List<EpisodeInsight> episodes = buildEpisodes(episodeList, insightMapper.episodes(dramaId, from, to),
                unlockByEpisode(dramaId, from, to));
        Map<LocalDate, Long> unlockByDay = new HashMap<>();
        insightMapper.unlocksByDay(dramaId, from, to)
                .forEach(row -> unlockByDay.put(row.getDay(), nz(row.getCnt())));

        List<DramaDailyPoint> series = buildSeries(first, today, insightMapper.daily(dramaId, from, to),
                unlockByDay);

        DramaInsightMapper.DramaTotals totals = insightMapper.totals(dramaId, from, to);
        long plays = totals == null ? 0L : nz(totals.getPlays());
        long finishes = totals == null ? 0L : nz(totals.getFinishes());
        DramaInsightSummary summary = new DramaInsightSummary(
                span,
                plays,
                totals == null ? 0L : nz(totals.getEpisodes()),
                finishes,
                rate(finishes, plays),
                totals == null ? 0L : nz(totals.getUsers()),
                unlockByDay.values().stream().mapToLong(Long::longValue).sum(),
                round(totals == null ? null : totals.getAvgProgress()));

        int freeEpisodes = (int) episodeList.stream().filter(e -> e.getFree() != null && e.getFree() == 1).count();
        String coverUrl = drama.getCoverKey() == null || drama.getCoverKey().isBlank()
                ? null : storage.presignGet(drama.getCoverKey(), COVER_TTL);
        DramaInsightResp.DramaCard card = new DramaInsightResp.DramaCard(
                drama.getId(),
                drama.getTitle(),
                coverUrl,
                drama.getStatus() == null ? 0 : drama.getStatus(),
                drama.getTotalEpisodes() == null ? episodeList.size() : drama.getTotalEpisodes(),
                freeEpisodes);

        return new DramaInsightResp(card, summary, series, episodes);
    }

    private List<DramaDailyPoint> buildSeries(LocalDate first, LocalDate today,
                                              List<DramaInsightMapper.DramaDaily> rows,
                                              Map<LocalDate, Long> unlockByDay) {
        Map<LocalDate, DramaInsightMapper.DramaDaily> byDay = new HashMap<>();
        rows.forEach(row -> byDay.put(row.getDay(), row));

        List<DramaDailyPoint> series = new ArrayList<>();
        for (LocalDate d = first; !d.isAfter(today); d = d.plusDays(1)) {
            DramaInsightMapper.DramaDaily row = byDay.get(d);
            series.add(new DramaDailyPoint(
                    d.toString(),
                    row == null ? 0L : nz(row.getPlays()),
                    row == null ? 0L : nz(row.getEpisodes()),
                    row == null ? 0L : nz(row.getFinishes()),
                    unlockByDay.getOrDefault(d, 0L),
                    row == null ? 0L : nz(row.getUsers())));
        }
        return series;
    }

    private List<EpisodeInsight> buildEpisodes(List<EpisodeEntity> episodeList,
                                               List<DramaInsightMapper.EpisodeStats> stats,
                                               Map<Integer, Long> unlocks) {
        Map<Integer, DramaInsightMapper.EpisodeStats> byNo = new HashMap<>();
        stats.forEach(row -> {
            if (row.getNo() != null) {
                byNo.put(row.getNo(), row);
            }
        });

        long firstUsers = 0L;
        if (!episodeList.isEmpty()) {
            DramaInsightMapper.EpisodeStats head = byNo.get(episodeList.get(0).getNo());
            firstUsers = head == null ? 0L : nz(head.getUsers());
        }

        List<EpisodeInsight> list = new ArrayList<>(episodeList.size());
        for (EpisodeEntity episode : episodeList) {
            int no = episode.getNo() == null ? 0 : episode.getNo();
            DramaInsightMapper.EpisodeStats row = byNo.get(no);
            long plays = row == null ? 0L : nz(row.getPlays());
            long finishes = row == null ? 0L : nz(row.getFinishes());
            long users = row == null ? 0L : nz(row.getUsers());
            list.add(new EpisodeInsight(
                    no,
                    episode.getId(),
                    episode.getFree() != null && episode.getFree() == 1,
                    episode.getCoinPrice() == null ? 0L : episode.getCoinPrice(),
                    plays,
                    users,
                    finishes,
                    rate(finishes, plays),
                    round(row == null ? null : row.getAvgProgress()),
                    unlocks.getOrDefault(no, 0L),
                    rate(users, firstUsers)));
        }
        return list;
    }

    private Map<Integer, Long> unlockByEpisode(long dramaId, LocalDateTime from, LocalDateTime to) {
        Map<Integer, Long> map = new HashMap<>();
        insightMapper.unlocksByEpisode(dramaId, from, to)
                .forEach(row -> {
                    if (row.getNo() != null) {
                        map.put(row.getNo(), nz(row.getCnt()));
                    }
                });
        return map;
    }

    /** 比值：分母 <= 0 给 0，否则三位小数。 */
    private static double rate(long numerator, long denominator) {
        if (denominator <= 0) {
            return 0d;
        }
        return BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), 3, RoundingMode.HALF_UP)
                .doubleValue();
    }

    /** 平均进度：null 给 0，封顶 1.0，三位小数。 */
    private static double round(Double value) {
        if (value == null) {
            return 0d;
        }
        double capped = Math.min(Math.max(value, 0d), 1d);
        return BigDecimal.valueOf(capped).setScale(3, RoundingMode.HALF_UP).doubleValue();
    }

    private static long nz(Long value) {
        return value == null ? 0L : value;
    }
}