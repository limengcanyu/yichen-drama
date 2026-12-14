package com.yichen.drama.insight.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.entity.CollectionEntity;
import com.yichen.drama.content.entity.CollectionItemEntity;
import com.yichen.drama.content.entity.DramaEntity;
import com.yichen.drama.content.mapper.CollectionItemMapper;
import com.yichen.drama.content.mapper.CollectionMapper;
import com.yichen.drama.content.mapper.DramaMapper;
import com.yichen.drama.insight.admin.api.CollectionDailyPoint;
import com.yichen.drama.insight.admin.api.CollectionInsightResp;
import com.yichen.drama.insight.admin.api.CollectionInsightSummary;
import com.yichen.drama.insight.admin.api.CollectionMemberInsight;
import com.yichen.drama.insight.admin.api.CollectionOverviewResp;
import com.yichen.drama.insight.admin.mapper.CollectionInsightMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 专题效果（P16-02）。
 *
 * 口径与 P10-02 漏斗一致：次数含匿名，人数只算 uid > 0。区别在归因——
 * 漏斗是同一个人从头走到尾，这里只做「点过的人里有多少也看过这部剧」的弱归因，
 * 因为剧可以被别的入口带进来，写成「专题带来的播放」是在骗自己。
 *
 * 草稿专题照样出数（多半全 0），运营可以在上架前先确认口径。
 */
@Service
public class AdminCollectionInsightService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_DAYS = 30;

    private final CollectionInsightMapper insightMapper;
    private final CollectionMapper collectionMapper;
    private final CollectionItemMapper itemMapper;
    private final DramaMapper dramaMapper;

    public AdminCollectionInsightService(CollectionInsightMapper insightMapper, CollectionMapper collectionMapper,
                                         CollectionItemMapper itemMapper, DramaMapper dramaMapper) {
        this.insightMapper = insightMapper;
        this.collectionMapper = collectionMapper;
        this.itemMapper = itemMapper;
        this.dramaMapper = dramaMapper;
    }

    public CollectionInsightResp load(long collectionId, Integer days) {
        int span = span(days);
        CollectionEntity collection = collectionMapper.selectById(collectionId);
        if (collection == null) {
            throw new BizException(ErrorCode.COLLECTION_NOT_FOUND);
        }

        LocalDate today = LocalDate.now(ZONE);
        LocalDateTime from = today.minusDays(span - 1L).atStartOfDay();
        LocalDateTime to = today.plusDays(1).atStartOfDay();

        Map<String, CollectionInsightMapper.EventAgg> aggs = insightMapper.eventAggs(collectionId, from, to)
                .stream()
                .collect(Collectors.toMap(CollectionInsightMapper.EventAgg::getName, Function.identity()));

        long shows = cnt(aggs.get("collection_show"));
        long views = cnt(aggs.get("collection_view"));
        long clicks = cnt(aggs.get("collection_click"));
        long showUsers = users(aggs.get("collection_show"));
        long viewUsers = users(aggs.get("collection_view"));
        long clickUsers = users(aggs.get("collection_click"));

        List<CollectionItemEntity> items = itemMapper.selectList(new LambdaQueryWrapper<CollectionItemEntity>()
                .eq(CollectionItemEntity::getCollectionId, collectionId)
                .orderByAsc(CollectionItemEntity::getSort)
                .orderByAsc(CollectionItemEntity::getId));
        List<Long> dramaIds = items.stream().map(CollectionItemEntity::getDramaId).toList();
        Map<Long, DramaEntity> dramas = dramaIds.isEmpty() ? Map.of()
                : dramaMapper.selectBatchIds(dramaIds).stream()
                        .collect(Collectors.toMap(DramaEntity::getId, Function.identity()));

        // 交集用 (剧, 人) 对算：集合在内存里做，比自关联两次的 SQL 好读，也与 P10-02 一致
        List<CollectionInsightMapper.DramaUid> clickPairs = insightMapper.clickPairs(collectionId, from, to)
                .stream().filter(pair -> pair.getUid() != null && pair.getUid() > 0).toList();
        List<CollectionInsightMapper.DramaUid> playPairs = dramaIds.isEmpty() ? List.of()
                : insightMapper.playPairs(dramaIds, from, to);

        Set<Long> clickUids = clickPairs.stream().map(CollectionInsightMapper.DramaUid::getUid)
                .collect(Collectors.toCollection(HashSet::new));
        Set<Long> playUids = playPairs.stream().map(CollectionInsightMapper.DramaUid::getUid)
                .collect(Collectors.toCollection(HashSet::new));

        // 只报交集：点过的人里有多少也看过成员剧。全体播放人数会混进别的入口，不进响应
        long clickedAndPlayed = clickUids.stream().filter(playUids::contains).count();

        CollectionInsightSummary summary = new CollectionInsightSummary(
                shows, views, clicks, showUsers, viewUsers, clickUsers, clickedAndPlayed,
                ratio(viewUsers, showUsers), ratio(clickUsers, viewUsers), ratio(clickedAndPlayed, clickUsers));

        return new CollectionInsightResp(span, collection.getId(), collection.getName(),
                collection.getStatus() == null ? 0 : collection.getStatus(),
                summary, daily(collectionId, from, to, span, today),
                members(items, dramas, insightMapper.clicksByDrama(collectionId, from, to), clickPairs, playPairs));
    }

    public List<CollectionOverviewResp> overview(Integer days) {
        int span = span(days);
        LocalDate today = LocalDate.now(ZONE);
        LocalDateTime from = today.minusDays(span - 1L).atStartOfDay();
        LocalDateTime to = today.plusDays(1).atStartOfDay();

        List<CollectionEntity> collections = collectionMapper.selectList(new LambdaQueryWrapper<CollectionEntity>()
                .orderByAsc(CollectionEntity::getSort)
                .orderByAsc(CollectionEntity::getId));
        if (collections.isEmpty()) {
            return List.of();
        }

        Map<Long, CollectionInsightMapper.CollectionAgg> aggs = insightMapper.overview(from, to).stream()
                .collect(Collectors.toMap(CollectionInsightMapper.CollectionAgg::getCollectionId, Function.identity()));
        Map<Long, Long> memberCounts = itemMapper.selectList(new LambdaQueryWrapper<CollectionItemEntity>()
                        .in(CollectionItemEntity::getCollectionId,
                                collections.stream().map(CollectionEntity::getId).toList()))
                .stream()
                .collect(Collectors.groupingBy(CollectionItemEntity::getCollectionId, Collectors.counting()));

        return collections.stream()
                .map(collection -> {
                    CollectionInsightMapper.CollectionAgg agg = aggs.get(collection.getId());
                    long shows = agg == null || agg.getShows() == null ? 0 : agg.getShows();
                    long views = agg == null || agg.getViews() == null ? 0 : agg.getViews();
                    long clicks = agg == null || agg.getClicks() == null ? 0 : agg.getClicks();
                    long users = agg == null || agg.getUsers() == null ? 0 : agg.getUsers();
                    return new CollectionOverviewResp(collection.getId(), collection.getName(),
                            collection.getStatus() == null ? 0 : collection.getStatus(),
                            memberCounts.getOrDefault(collection.getId(), 0L).intValue(),
                            shows, views, clicks, users, ratio(clicks, views));
                })
                // 先按「进入次数」排，没数据（多半是草稿）的自然沉底，再按运营顺序兜住并列
                .sorted(Comparator.comparingLong(CollectionOverviewResp::views).reversed()
                        .thenComparingLong(CollectionOverviewResp::id))
                .toList();
    }

    /** 连续日期补洞：没数据的那天给 0，否则折线会把空档连成一条斜线。 */
    private List<CollectionDailyPoint> daily(long collectionId, LocalDateTime from, LocalDateTime to, int span,
                                             LocalDate today) {
        Map<LocalDate, CollectionInsightMapper.DayClicks> byDay = insightMapper.daily(collectionId, from, to)
                .stream()
                .collect(Collectors.toMap(CollectionInsightMapper.DayClicks::getDay, Function.identity()));

        List<CollectionDailyPoint> points = new ArrayList<>(span);
        for (int i = span - 1; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            CollectionInsightMapper.DayClicks row = byDay.get(day);
            points.add(new CollectionDailyPoint(day,
                    row == null || row.getShows() == null ? 0 : row.getShows(),
                    row == null || row.getViews() == null ? 0 : row.getViews(),
                    row == null || row.getClicks() == null ? 0 : row.getClicks()));
        }
        return points;
    }

    private List<CollectionMemberInsight> members(List<CollectionItemEntity> items, Map<Long, DramaEntity> dramas,
                                                  List<CollectionInsightMapper.DramaClickAgg> clicks,
                                                  List<CollectionInsightMapper.DramaUid> clickPairs,
                                                  List<CollectionInsightMapper.DramaUid> playPairs) {
        // 次数要用 count(*)，所以取聚合结果；人数与交集用 (剧, 人) 对
        Map<Long, CollectionInsightMapper.DramaClickAgg> clicksByDrama = clicks.stream()
                .collect(Collectors.toMap(CollectionInsightMapper.DramaClickAgg::getDramaId, Function.identity()));
        Map<Long, Set<Long>> clickSet = groupUids(clickPairs);
        Map<Long, Set<Long>> playSet = groupUids(playPairs);

        return items.stream()
                .map(item -> {
                    long dramaId = item.getDramaId();
                    DramaEntity drama = dramas.get(dramaId);
                    CollectionInsightMapper.DramaClickAgg agg = clicksByDrama.get(dramaId);
                    Set<Long> clickers = clickSet.getOrDefault(dramaId, Set.of());
                    Set<Long> players = playSet.getOrDefault(dramaId, Set.of());
                    long clickedAndPlayed = clickers.stream().filter(players::contains).count();
                    return new CollectionMemberInsight(dramaId,
                            drama == null ? "已删除的剧" : drama.getTitle(),
                            agg == null || agg.getCnt() == null ? 0L : agg.getCnt(),
                            agg == null || agg.getUsers() == null ? 0L : agg.getUsers(),
                            clickedAndPlayed,
                            ratio(clickedAndPlayed, clickers.size()));
                })
                .toList();
    }

    private static Map<Long, Set<Long>> groupUids(List<CollectionInsightMapper.DramaUid> pairs) {
        Map<Long, Set<Long>> grouped = new HashMap<>();
        for (CollectionInsightMapper.DramaUid pair : pairs) {
            grouped.computeIfAbsent(pair.getDramaId(), key -> new HashSet<>()).add(pair.getUid());
        }
        return grouped;
    }

    private static int span(Integer days) {
        int span = days == null ? 7 : days;
        if (span < 1 || span > MAX_DAYS) {
            throw new BizException(ErrorCode.PARAM_INVALID, "days 需在 1–30 之间");
        }
        return span;
    }

    private static long cnt(CollectionInsightMapper.EventAgg agg) {
        return agg == null || agg.getCnt() == null ? 0L : agg.getCnt();
    }

    private static long users(CollectionInsightMapper.EventAgg agg) {
        return agg == null || agg.getUsers() == null ? 0L : agg.getUsers();
    }

    private static double ratio(long numerator, long denominator) {
        if (denominator <= 0) {
            return 0d;
        }
        return BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), 3, RoundingMode.HALF_UP)
                .doubleValue();
    }
}