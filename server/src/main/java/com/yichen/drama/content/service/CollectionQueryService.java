package com.yichen.drama.content.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.api.CollectionBriefResp;
import com.yichen.drama.content.api.CollectionDetailResp;
import com.yichen.drama.content.api.DramaBriefResp;
import com.yichen.drama.content.domain.ContentStatus;
import com.yichen.drama.content.entity.CollectionEntity;
import com.yichen.drama.content.entity.CollectionItemEntity;
import com.yichen.drama.content.entity.DramaEntity;
import com.yichen.drama.content.mapper.CollectionItemMapper;
import com.yichen.drama.content.mapper.CollectionMapper;
import com.yichen.drama.content.mapper.DramaMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 专题只读查询（观众端）。三条查询拼一次结果：专题、成员、成员剧，
 * 交集在内存里做，不按专题逐个查库。
 */
@Service
public class CollectionQueryService {

    private final CollectionMapper collectionMapper;
    private final CollectionItemMapper itemMapper;
    private final DramaMapper dramaMapper;
    private final CoverUrlFactory coverUrlFactory;

    public CollectionQueryService(CollectionMapper collectionMapper, CollectionItemMapper itemMapper,
                                  DramaMapper dramaMapper, CoverUrlFactory coverUrlFactory) {
        this.collectionMapper = collectionMapper;
        this.itemMapper = itemMapper;
        this.dramaMapper = dramaMapper;
        this.coverUrlFactory = coverUrlFactory;
    }

    /** 上架专题，成员剧全部下架的专题不返回——观众端一屏空卡带没有意义。 */
    public List<CollectionBriefResp> listPublished() {
        List<CollectionEntity> collections = collectionMapper.selectList(new LambdaQueryWrapper<CollectionEntity>()
                .eq(CollectionEntity::getStatus, ContentStatus.COLLECTION_PUBLISHED)
                .orderByAsc(CollectionEntity::getSort)
                .orderByAsc(CollectionEntity::getId));
        if (collections.isEmpty()) {
            return List.of();
        }
        Map<Long, List<DramaEntity>> members = membersByCollection(collections.stream().map(CollectionEntity::getId).toList());
        List<CollectionBriefResp> list = new ArrayList<>(collections.size());
        for (CollectionEntity collection : collections) {
            List<DramaEntity> dramas = members.getOrDefault(collection.getId(), List.of());
            if (dramas.isEmpty()) {
                continue;
            }
            DramaEntity cover = pickCover(collection, dramas);
            list.add(new CollectionBriefResp(collection.getId(), collection.getName(), collection.getSummary(),
                    cover.getId(), coverUrlFactory.of(cover.getCoverKey()), dramas.size()));
        }
        return list;
    }

    public CollectionDetailResp detail(long collectionId) {
        CollectionEntity collection = collectionMapper.selectById(collectionId);
        if (collection == null || collection.getStatus() == null
                || collection.getStatus() != ContentStatus.COLLECTION_PUBLISHED) {
            throw new BizException(ErrorCode.COLLECTION_NOT_FOUND);
        }
        List<DramaEntity> dramas = membersByCollection(List.of(collectionId))
                .getOrDefault(collectionId, List.of());
        List<DramaBriefResp> briefs = dramas.stream()
                .map(d -> new DramaBriefResp(d.getId(), d.getTitle(), d.getSlug(), d.getSubtitle(),
                        coverUrlFactory.of(d.getCoverKey()),
                        d.getTotalEpisodes() == null ? 0 : d.getTotalEpisodes(),
                        d.getHotScore() == null
                                ? (d.getHeat() == null ? 0L : d.getHeat())
                                : d.getHotScore()))
                .toList();
        return new CollectionDetailResp(collection.getId(), collection.getName(), collection.getSummary(), briefs);
    }

    /** collectionId → 已上线成员剧（保持 sort 顺序）。 */
    private Map<Long, List<DramaEntity>> membersByCollection(List<Long> collectionIds) {
        List<CollectionItemEntity> items = itemMapper.selectList(new LambdaQueryWrapper<CollectionItemEntity>()
                .in(CollectionItemEntity::getCollectionId, collectionIds)
                .orderByAsc(CollectionItemEntity::getSort)
                .orderByAsc(CollectionItemEntity::getId));
        if (items.isEmpty()) {
            return Map.of();
        }
        Set<Long> dramaIds = items.stream().map(CollectionItemEntity::getDramaId).collect(java.util.stream.Collectors.toSet());
        Map<Long, DramaEntity> online = new HashMap<>();
        dramaMapper.selectList(new LambdaQueryWrapper<DramaEntity>()
                        .in(DramaEntity::getId, dramaIds)
                        .eq(DramaEntity::getStatus, ContentStatus.DRAMA_ONLINE))
                .forEach(d -> online.put(d.getId(), d));

        Map<Long, List<DramaEntity>> result = new LinkedHashMap<>();
        for (CollectionItemEntity item : items) {
            DramaEntity drama = online.get(item.getDramaId());
            if (drama == null) {
                continue;
            }
            result.computeIfAbsent(item.getCollectionId(), k -> new ArrayList<>()).add(drama);
        }
        return result;
    }

    /** 指定了封面剧就用它；没指定或指定的剧已下架，退回排第一的成员。 */
    private DramaEntity pickCover(CollectionEntity collection, List<DramaEntity> dramas) {
        Long coverId = collection.getCoverDramaId();
        if (coverId != null) {
            for (DramaEntity drama : dramas) {
                if (coverId.equals(drama.getId())) {
                    return drama;
                }
            }
        }
        return dramas.isEmpty() ? null : dramas.get(0);
    }
}