package com.yichen.drama.content.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yichen.drama.admin.domain.AdminCapability;
import com.yichen.drama.admin.domain.AdminGuard;
import com.yichen.drama.admin.service.AdminAuditService;
import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.admin.api.AdminCollectionBriefResp;
import com.yichen.drama.content.admin.api.AdminCollectionDetailResp;
import com.yichen.drama.content.admin.api.AdminCollectionItemResp;
import com.yichen.drama.content.admin.api.CreateCollectionReq;
import com.yichen.drama.content.admin.api.UpdateCollectionReq;
import com.yichen.drama.content.domain.ContentStatus;
import com.yichen.drama.content.entity.CollectionEntity;
import com.yichen.drama.content.entity.CollectionItemEntity;
import com.yichen.drama.content.entity.DramaEntity;
import com.yichen.drama.content.mapper.CollectionItemMapper;
import com.yichen.drama.content.mapper.CollectionMapper;
import com.yichen.drama.content.mapper.DramaMapper;
import com.yichen.drama.content.service.CoverUrlFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 后台专题管理。成员是整表替换语义：请求里的顺序就是专题顺序。
 * 所有写操作都记审计，动作名见 AdminAuditActions。
 */
@Service
public class AdminCollectionService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    /** 一个专题最多几部剧：超出这个数专题页就不是「一屏看完」了。 */
    private static final int MAX_ITEMS = 30;
    /** 成员顺序按 10 递增，给日后插队留空当。 */
    private static final int SORT_STEP = 10;

    private final CollectionMapper collectionMapper;
    private final CollectionItemMapper itemMapper;
    private final DramaMapper dramaMapper;
    private final CoverUrlFactory coverUrlFactory;
    private final AdminAuditService auditService;

    public AdminCollectionService(CollectionMapper collectionMapper, CollectionItemMapper itemMapper,
                                  DramaMapper dramaMapper, CoverUrlFactory coverUrlFactory,
                                  AdminAuditService auditService) {
        this.collectionMapper = collectionMapper;
        this.itemMapper = itemMapper;
        this.dramaMapper = dramaMapper;
        this.coverUrlFactory = coverUrlFactory;
        this.auditService = auditService;
    }

    public PageResult<AdminCollectionBriefResp> list(Integer status, String keyword, int page, int size) {
        LambdaQueryWrapper<CollectionEntity> query = new LambdaQueryWrapper<>();
        if (status != null) {
            query.eq(CollectionEntity::getStatus, status);
        }
        if (keyword != null && !keyword.isBlank()) {
            query.like(CollectionEntity::getName, keyword.trim());
        }
        query.orderByAsc(CollectionEntity::getSort).orderByDesc(CollectionEntity::getId);

        Page<CollectionEntity> result = collectionMapper.selectPage(Page.of(page, size), query);
        if (result.getRecords().isEmpty()) {
            return PageResult.of(List.of(), result.getTotal(), page, size);
        }
        List<Long> ids = result.getRecords().stream().map(CollectionEntity::getId).toList();
        Map<Long, List<Long>> membersByCollection = itemMapper.selectList(
                        new LambdaQueryWrapper<CollectionItemEntity>().in(CollectionItemEntity::getCollectionId, ids))
                .stream()
                .collect(Collectors.groupingBy(CollectionItemEntity::getCollectionId,
                        Collectors.mapping(CollectionItemEntity::getDramaId, Collectors.toList())));
        Map<Long, DramaEntity> dramas = dramasOf(membersByCollection.values().stream()
                .flatMap(List::stream).collect(Collectors.toSet()));

        List<AdminCollectionBriefResp> list = result.getRecords().stream()
                .map(collection -> {
                    List<Long> memberIds = membersByCollection.getOrDefault(collection.getId(), List.of());
                    DramaEntity cover = pickCover(collection, memberIds, dramas);
                    return new AdminCollectionBriefResp(collection.getId(), collection.getName(),
                            collection.getSummary(), collection.getStatus() == null ? 0 : collection.getStatus(),
                            collection.getCoverDramaId(), memberIds.size(),
                            cover == null ? null : coverUrlFactory.of(cover.getCoverKey()),
                            toMillis(collection.getUpdatedAt()));
                })
                .toList();
        return PageResult.of(list, result.getTotal(), page, size);
    }

    public AdminCollectionDetailResp detail(long collectionId) {
        CollectionEntity collection = requireCollection(collectionId);
        List<CollectionItemEntity> items = itemMapper.selectList(new LambdaQueryWrapper<CollectionItemEntity>()
                .eq(CollectionItemEntity::getCollectionId, collectionId)
                .orderByAsc(CollectionItemEntity::getSort)
                .orderByAsc(CollectionItemEntity::getId));
        Map<Long, DramaEntity> dramas = dramasOf(items.stream()
                .map(CollectionItemEntity::getDramaId).collect(Collectors.toSet()));
        List<AdminCollectionItemResp> rows = items.stream()
                .map(item -> {
                    DramaEntity drama = dramas.get(item.getDramaId());
                    if (drama == null) {
                        return new AdminCollectionItemResp(item.getDramaId(), "（剧已删除）", null, null, -1,
                                item.getSort());
                    }
                    return new AdminCollectionItemResp(drama.getId(), drama.getTitle(), drama.getSubtitle(),
                            coverUrlFactory.of(drama.getCoverKey()),
                            drama.getStatus() == null ? -1 : drama.getStatus(), item.getSort());
                })
                .toList();
        return new AdminCollectionDetailResp(collection.getId(), collection.getName(), collection.getSummary(),
                collection.getCoverDramaId(), collection.getSort() == null ? 0 : collection.getSort(),
                collection.getStatus() == null ? 0 : collection.getStatus(), rows);
    }

    @Transactional
    public long create(CreateCollectionReq req) {
        CollectionEntity collection = new CollectionEntity();
        collection.setName(req.name().trim());
        collection.setSummary(blankToNull(req.summary()));
        collection.setSort(nextSort());
        collection.setStatus(ContentStatus.COLLECTION_DRAFT);
        collectionMapper.insert(collection);
        auditService.record("collection.create", "collection", String.valueOf(collection.getId()),
                "{\"name\":" + quote(collection.getName()) + "}");
        return collection.getId();
    }

    @Transactional
    public void update(long collectionId, UpdateCollectionReq req) {
        requireCollection(collectionId);
        if (req.coverDramaId() != null && !isMember(collectionId, req.coverDramaId())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "封面只能从专题里的剧选");
        }
        int updated = collectionMapper.update(null, new LambdaUpdateWrapper<CollectionEntity>()
                .eq(CollectionEntity::getId, collectionId)
                .set(CollectionEntity::getName, req.name().trim())
                .set(CollectionEntity::getSummary, blankToNull(req.summary()))
                .set(CollectionEntity::getCoverDramaId, req.coverDramaId()));
        if (updated == 0) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        auditService.record("collection.update", "collection", String.valueOf(collectionId),
                "{\"name\":" + quote(req.name().trim()) + ",\"coverDramaId\":" + req.coverDramaId() + "}");
    }

    /** 整表替换：先删后插，数组顺序即 sort。重复 id 去重但不能静默吞掉超限。 */
    @Transactional
    public void replaceItems(long collectionId, List<Long> dramaIds) {
        requireCollection(collectionId);
        LinkedHashSet<Long> ordered = new LinkedHashSet<>();
        for (Long id : dramaIds) {
            if (id == null) {
                throw new BizException(ErrorCode.PARAM_INVALID, "dramaIds 里不能有空值");
            }
            ordered.add(id);
        }
        if (ordered.size() > MAX_ITEMS) {
            throw new BizException(ErrorCode.PARAM_INVALID, "一个专题最多 " + MAX_ITEMS + " 部剧");
        }

        Map<Long, DramaEntity> dramas = dramasOf(ordered);
        for (Long dramaId : ordered) {
            DramaEntity drama = dramas.get(dramaId);
            if (drama == null) {
                throw new BizException(ErrorCode.PARAM_INVALID, "剧集不存在：" + dramaId);
            }
            if (drama.getStatus() == null || drama.getStatus() != ContentStatus.DRAMA_ONLINE) {
                throw new BizException(ErrorCode.PARAM_INVALID, "只能选已上线的剧集：" + drama.getTitle());
            }
        }

        itemMapper.delete(new LambdaQueryWrapper<CollectionItemEntity>()
                .eq(CollectionItemEntity::getCollectionId, collectionId));
        int sort = 0;
        for (Long dramaId : ordered) {
            CollectionItemEntity item = new CollectionItemEntity();
            item.setCollectionId(collectionId);
            item.setDramaId(dramaId);
            item.setSort(sort);
            itemMapper.insert(item);
            sort += SORT_STEP;
        }

        // 封面指向的剧被移出专题：清掉，回落到「取排第一的成员」
        CollectionEntity collection = requireCollection(collectionId);
        Long coverId = collection.getCoverDramaId();
        if (coverId != null && !ordered.contains(coverId)) {
            collectionMapper.update(null, new LambdaUpdateWrapper<CollectionEntity>()
                    .eq(CollectionEntity::getId, collectionId)
                    .set(CollectionEntity::getCoverDramaId, null));
        }
        auditService.record("collection.items", "collection", String.valueOf(collectionId),
                "{\"count\":" + ordered.size() + "}");
    }

    @Transactional
    public void changeStatus(long collectionId, int status) {
        if (status != ContentStatus.COLLECTION_DRAFT && status != ContentStatus.COLLECTION_PUBLISHED) {
            throw new BizException(ErrorCode.PARAM_INVALID, "status 只能是 0 或 1");
        }
        requireCollection(collectionId);
        if (status == ContentStatus.COLLECTION_PUBLISHED) {
            long items = itemMapper.selectCount(new LambdaQueryWrapper<CollectionItemEntity>()
                    .eq(CollectionItemEntity::getCollectionId, collectionId));
            if (items == 0) {
                throw new BizException(ErrorCode.COLLECTION_EMPTY);
            }
        }
        int updated = collectionMapper.update(null, new LambdaUpdateWrapper<CollectionEntity>()
                .eq(CollectionEntity::getId, collectionId)
                .set(CollectionEntity::getStatus, status));
        if (updated == 0) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        auditService.record(status == ContentStatus.COLLECTION_PUBLISHED ? "collection.publish" : "collection.offline",
                "collection", String.valueOf(collectionId), "{\"status\":" + status + "}");
    }

    /** 删除是不可逆的，和剧的删除一样要 COLLECTION_DELETE。 */
    @Transactional
    public void delete(long collectionId) {
        AdminGuard.require(AdminCapability.COLLECTION_DELETE);
        requireCollection(collectionId);
        itemMapper.delete(new LambdaQueryWrapper<CollectionItemEntity>()
                .eq(CollectionItemEntity::getCollectionId, collectionId));
        collectionMapper.deleteById(collectionId);
        auditService.record("collection.delete", "collection", String.valueOf(collectionId), "{}");
    }

    private CollectionEntity requireCollection(long collectionId) {
        CollectionEntity collection = collectionMapper.selectById(collectionId);
        if (collection == null) {
            throw new BizException(ErrorCode.COLLECTION_NOT_FOUND);
        }
        return collection;
    }

    private boolean isMember(long collectionId, long dramaId) {
        Long count = itemMapper.selectCount(new LambdaQueryWrapper<CollectionItemEntity>()
                .eq(CollectionItemEntity::getCollectionId, collectionId)
                .eq(CollectionItemEntity::getDramaId, dramaId));
        return count != null && count > 0;
    }

    private int nextSort() {
        Long count = collectionMapper.selectCount(null);
        return (int) ((count == null ? 0 : count) + 1) * SORT_STEP;
    }

    private Map<Long, DramaEntity> dramasOf(Set<Long> dramaIds) {
        if (dramaIds.isEmpty()) {
            return Map.of();
        }
        return dramaMapper.selectList(new LambdaQueryWrapper<DramaEntity>().in(DramaEntity::getId, dramaIds))
                .stream()
                .collect(Collectors.toMap(DramaEntity::getId, Function.identity()));
    }

    private DramaEntity pickCover(CollectionEntity collection, List<Long> memberIds, Map<Long, DramaEntity> dramas) {
        Long coverId = collection.getCoverDramaId();
        if (coverId != null && dramas.containsKey(coverId)) {
            return dramas.get(coverId);
        }
        List<Long> ordered = new ArrayList<>(memberIds);
        return ordered.isEmpty() ? null : dramas.get(ordered.get(0));
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** 审计 detail 是手拼 JSON，字符串里只可能来自运营输入，引号要转义。 */
    private String quote(String value) {
        return "\"" + (value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"")) + "\"";
    }

    private static Long toMillis(LocalDateTime time) {
        return time == null ? null : time.atZone(ZONE).toInstant().toEpochMilli();
    }
}
