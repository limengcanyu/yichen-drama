package com.yichen.drama.content.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.api.CategoryResp;
import com.yichen.drama.content.api.DramaBriefResp;
import com.yichen.drama.content.api.DramaDetailResp;
import com.yichen.drama.content.api.EpisodeResp;
import com.yichen.drama.content.api.PageParams;
import com.yichen.drama.content.api.RankingItemResp;
import com.yichen.drama.content.api.RankingsResp;
import com.yichen.drama.content.api.TheaterResp;
import com.yichen.drama.content.api.TheaterSectionResp;
import com.yichen.drama.content.domain.ContentStatus;
import com.yichen.drama.content.domain.DramaSort;
import com.yichen.drama.content.domain.RankingType;
import com.yichen.drama.content.domain.TheaterDramaRow;
import com.yichen.drama.content.entity.CategoryEntity;
import com.yichen.drama.content.entity.DramaEntity;
import com.yichen.drama.content.entity.EpisodeEntity;
import com.yichen.drama.content.mapper.CategoryMapper;
import com.yichen.drama.content.mapper.DramaMapper;
import com.yichen.drama.content.mapper.EpisodeMapper;
import com.yichen.drama.infra.storage.ObjectStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 内容只读查询。写接口在后台模块，这里不碰状态变更。 */
@Service
public class ContentQueryService {

    private static final Logger log = LoggerFactory.getLogger(ContentQueryService.class);

    private static final Duration COVER_TTL = Duration.ofMinutes(15);

    private final CategoryMapper categoryMapper;
    private final DramaMapper dramaMapper;
    private final EpisodeMapper episodeMapper;
    private final ObjectStorage storage;

    public ContentQueryService(CategoryMapper categoryMapper, DramaMapper dramaMapper,
                               EpisodeMapper episodeMapper, ObjectStorage storage) {
        this.categoryMapper = categoryMapper;
        this.dramaMapper = dramaMapper;
        this.episodeMapper = episodeMapper;
        this.storage = storage;
    }

    public List<CategoryResp> listCategories() {
        List<CategoryEntity> rows = categoryMapper.selectList(new LambdaQueryWrapper<CategoryEntity>()
                .eq(CategoryEntity::getStatus, ContentStatus.CATEGORY_ENABLED)
                .orderByAsc(CategoryEntity::getSort)
                .orderByAsc(CategoryEntity::getId));
        return rows.stream().map(c -> new CategoryResp(c.getId(), c.getName())).toList();
    }

    public PageResult<DramaBriefResp> listDramas(Long categoryId, PageParams params) {
        LambdaQueryWrapper<DramaEntity> query = new LambdaQueryWrapper<DramaEntity>()
                .eq(DramaEntity::getStatus, ContentStatus.DRAMA_ONLINE);
        if (categoryId != null) {
            query.eq(DramaEntity::getCategoryId, categoryId);
        }
        if (params.sort() == DramaSort.NEW) {
            query.orderByDesc(DramaEntity::getPublishedAt);
        } else {
            query.orderByDesc(DramaEntity::getHotScore);
        }
        query.orderByDesc(DramaEntity::getId);

        Page<DramaEntity> page = dramaMapper.selectPage(
                Page.of(params.page(), params.size()), query);
        List<DramaBriefResp> list = page.getRecords().stream().map(this::toBrief).toList();
        return PageResult.of(list, page.getTotal(), params.page(), params.size());
    }

    /**
     * 榜单：一次性给前 N 名，不分页。名次在这里算，前端不参与。
     * 只出上线剧；空榜单返回空数组而不是报错（冷启动是正常状态）。
     */
    public RankingsResp rankings(RankingType type, Integer limit) {
        int safeLimit = limit == null || limit < 1 ? DEFAULT_RANKING_LIMIT : Math.min(limit, MAX_RANKING_LIMIT);
        LambdaQueryWrapper<DramaEntity> query = new LambdaQueryWrapper<DramaEntity>()
                .eq(DramaEntity::getStatus, ContentStatus.DRAMA_ONLINE);
        if (type == RankingType.NEW) {
            query.orderByDesc(DramaEntity::getPublishedAt);
        } else {
            query.orderByDesc(DramaEntity::getHotScore);
        }
        // 排序值相同的剧按 id 兜底，避免两次请求顺序漂移
        query.orderByDesc(DramaEntity::getId);
        // 用 last 拼 limit：走的是 MP 的分页语义会把 total 也算一遍，榜单不需要
        query.last("LIMIT " + safeLimit);

        List<DramaEntity> rows = dramaMapper.selectList(query);
        List<RankingItemResp> items = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            items.add(new RankingItemResp(i + 1, toBrief(rows.get(i))));
        }
        return new RankingsResp(type.key(), type.title(), items);
    }

    /**
     * 剧场：一页给全部分类 + 每类前 N 部。
     * 只返回「确实有上线剧」的分类——空分类点进去是空的，比看不到更差；
     * 顺序按 category.sort，用 LinkedHashMap 归组后再按分类顺序输出。
     */
    public TheaterResp theater(Integer perCategory) {
        int safe = perCategory == null || perCategory < 1
                ? DEFAULT_THEATER_PER_CATEGORY
                : Math.min(perCategory, MAX_THEATER_PER_CATEGORY);

        List<TheaterDramaRow> rows = dramaMapper.selectTheaterRows(safe);
        Map<Long, List<TheaterDramaRow>> grouped = new LinkedHashMap<>();
        Map<Long, Long> totals = new LinkedHashMap<>();
        for (TheaterDramaRow row : rows) {
            grouped.computeIfAbsent(row.getCategoryId(), k -> new ArrayList<>()).add(row);
            totals.put(row.getCategoryId(), row.getCnt() == null ? 0L : row.getCnt());
        }

        List<CategoryEntity> categories = categoryMapper.selectList(new LambdaQueryWrapper<CategoryEntity>()
                .eq(CategoryEntity::getStatus, ContentStatus.CATEGORY_ENABLED)
                .orderByAsc(CategoryEntity::getSort)
                .orderByAsc(CategoryEntity::getId));

        List<TheaterSectionResp> sections = new ArrayList<>();
        for (CategoryEntity category : categories) {
            List<TheaterDramaRow> list = grouped.get(category.getId());
            if (list == null || list.isEmpty()) {
                continue;
            }
            List<DramaBriefResp> dramas = list.stream()
                    .map(r -> new DramaBriefResp(
                            r.getId(),
                            r.getTitle(),
                            r.getSlug(),
                            r.getSubtitle(),
                            coverUrl(r.getCoverKey()),
                            r.getTotalEpisodes() == null ? 0 : r.getTotalEpisodes(),
                            r.getHotScore() == null ? 0L : r.getHotScore()))
                    .toList();
            sections.add(new TheaterSectionResp(
                    new CategoryResp(category.getId(), category.getName()),
                    totals.getOrDefault(category.getId(), 0L),
                    dramas));
        }
        return new TheaterResp(safe, sections);
    }

    /** 剧场每类默认露出 6 部，上限 12（横滑一屏半到三屏）。 */
    public static final int DEFAULT_THEATER_PER_CATEGORY = 6;
    public static final int MAX_THEATER_PER_CATEGORY = 12;

    /** 榜单默认容量与上限：一屏能记住的名次数。 */
    public static final int DEFAULT_RANKING_LIMIT = 10;
    public static final int MAX_RANKING_LIMIT = 20;

    /** 关键词上限：前端 maxlength 30，后端同频校验，超长直接拒。 */
    public static final int MAX_KEYWORD_LENGTH = 30;

    /** 相关推荐默认 6 部（移动端 2 列 × 3 行），上限 12。 */
    public static final int DEFAULT_RELATED_LIMIT = 6;
    public static final int MAX_RELATED_LIMIT = 12;

    /**
     * 详情页「猜你喜欢」：同分类优先，不足时按热度补足其它分类。
     * 当前剧不存在或未上线一律返回空数组——related 是详情页的附属区块，
     * 不该用 404 把整页拖成错误页（P9-01 D-04）。
     */
    public List<DramaBriefResp> related(long dramaId, Integer limit) {
        int safe = limit == null || limit < 1
                ? DEFAULT_RELATED_LIMIT
                : Math.min(limit, MAX_RELATED_LIMIT);

        DramaEntity self = dramaMapper.selectById(dramaId);
        if (self == null || self.getStatus() != ContentStatus.DRAMA_ONLINE) {
            return List.of();
        }
        return dramaMapper.selectRelated(dramaId, self.getCategoryId(), safe).stream()
                .map(this::toBrief)
                .toList();
    }

    /**
     * 剧名 / 副标题模糊搜索，只出上线剧。排序走热度，用户想找的是「那部火剧」。
     */
    public PageResult<DramaBriefResp> searchDramas(String keyword, PageParams params) {
        String kw = keyword == null ? "" : keyword.trim();
        if (kw.isEmpty() || kw.length() > MAX_KEYWORD_LENGTH) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
        // 转义 LIKE 元字符：否则用户输一个 % 就是全表扫描
        String pattern = "%" + kw.replace("|", "||").replace("%", "|%").replace("_", "|_") + "%";
        LambdaQueryWrapper<DramaEntity> query = new LambdaQueryWrapper<DramaEntity>()
                .eq(DramaEntity::getStatus, ContentStatus.DRAMA_ONLINE)
                .apply("(title LIKE {0} ESCAPE '|' OR subtitle LIKE {0} ESCAPE '|')", pattern)
                .orderByDesc(DramaEntity::getHotScore)
                .orderByDesc(DramaEntity::getId);

        Page<DramaEntity> page = dramaMapper.selectPage(
                Page.of(params.page(), params.size()), query);
        List<DramaBriefResp> list = page.getRecords().stream().map(this::toBrief).toList();
        return PageResult.of(list, page.getTotal(), params.page(), params.size());
    }

    public DramaDetailResp getDrama(long dramaId) {
        DramaEntity drama = dramaMapper.selectById(dramaId);
        // 下架与不存在对外同码，避免借此探测未发布的剧
        if (drama == null || drama.getStatus() != ContentStatus.DRAMA_ONLINE) {
            throw new BizException(ErrorCode.DRAMA_NOT_FOUND);
        }
        List<EpisodeEntity> episodes = episodeMapper.selectList(new LambdaQueryWrapper<EpisodeEntity>()
                .eq(EpisodeEntity::getDramaId, dramaId)
                .eq(EpisodeEntity::getStatus, ContentStatus.EPISODE_READY)
                .orderByAsc(EpisodeEntity::getNo));

        return new DramaDetailResp(
                drama.getId(),
                drama.getTitle(),
                drama.getSlug(),
                drama.getSubtitle(),
                drama.getDescription(),
                coverUrl(drama.getCoverKey()),
                drama.getTotalEpisodes() == null ? 0 : drama.getTotalEpisodes(),
                hotOf(drama),
                episodes.stream().map(this::toEpisode).toList(),
                false);
    }

    private DramaBriefResp toBrief(DramaEntity drama) {
        return new DramaBriefResp(
                drama.getId(),
                drama.getTitle(),
                drama.getSlug(),
                drama.getSubtitle(),
                coverUrl(drama.getCoverKey()),
                drama.getTotalEpisodes() == null ? 0 : drama.getTotalEpisodes(),
                hotOf(drama));
    }

    /** 对外的「热度」= 排序分；没有排序分的历史数据退回累计值，别显示成 0。 */
    private long hotOf(DramaEntity drama) {
        if (drama.getHotScore() != null) {
            return drama.getHotScore();
        }
        return drama.getHeat() == null ? 0L : drama.getHeat();
    }

    private EpisodeResp toEpisode(EpisodeEntity episode) {
        boolean free = episode.getFree() != null && episode.getFree() == 1;
        return new EpisodeResp(
                episode.getId(),
                episode.getNo(),
                episode.getTitle(),
                episode.getDurationSec() == null ? 0 : episode.getDurationSec(),
                free,
                episode.getCoinPrice() == null ? 0L : episode.getCoinPrice(),
                // P4 接解锁记录后改为按 uid 判断，前端已按这个字段渲染锁
                !free);
    }

    /** 封面缺失或签名失败都不该让列表 500：降级为 null，前端放占位图。 */
    private String coverUrl(String coverKey) {
        if (coverKey == null || coverKey.isBlank()) {
            return null;
        }
        try {
            return storage.presignGet(coverKey, COVER_TTL);
        } catch (RuntimeException e) {
            log.warn("presign cover failed key={}", coverKey, e);
            return null;
        }
    }
}