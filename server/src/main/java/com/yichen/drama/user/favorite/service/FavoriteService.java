package com.yichen.drama.user.favorite.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.api.PageParams;
import com.yichen.drama.content.entity.DramaEntity;
import com.yichen.drama.content.mapper.DramaMapper;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.user.favorite.api.FavoriteItemResp;
import com.yichen.drama.user.favorite.domain.FavoriteRules;
import com.yichen.drama.user.favorite.entity.FavoriteEntity;
import com.yichen.drama.user.favorite.mapper.FavoriteMapper;
import com.yichen.drama.user.favorite.mapper.FavoriteRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 追剧收藏：加/取消（幂等）、我的追剧列表、详情页标记。 */
@Service
public class FavoriteService {

    private static final Logger log = LoggerFactory.getLogger(FavoriteService.class);
    private static final Duration COVER_TTL = Duration.ofMinutes(15);

    private final FavoriteMapper favoriteMapper;
    private final DramaMapper dramaMapper;
    private final ObjectStorage storage;

    public FavoriteService(FavoriteMapper favoriteMapper, DramaMapper dramaMapper,
                           ObjectStorage storage) {
        this.favoriteMapper = favoriteMapper;
        this.dramaMapper = dramaMapper;
        this.storage = storage;
    }

    /** 收藏结果：当前是否在追 + 当前追剧总数 */
    public record ToggleResult(boolean favorited, long total) {
    }

    /**
     * 加/取消收藏。同一目标值重复调用不报错、不改数据，保证前端重试安全。
     * 加收藏要求剧在线；取消不校验，剧下线了也得能取关。
     */
    public ToggleResult toggle(long uid, long dramaId, boolean favorited) {
        if (favorited) {
            DramaEntity drama = dramaMapper.selectById(dramaId);
            if (drama == null) {
                throw new BizException(ErrorCode.DRAMA_NOT_FOUND);
            }
            if (!Integer.valueOf(1).equals(drama.getStatus())) {
                throw new BizException(ErrorCode.DRAMA_OFFLINE);
            }
        }

        FavoriteEntity existing = find(uid, dramaId);
        boolean already = existing != null && !Integer.valueOf(1).equals(existing.getDeleted());
        if (already == favorited) {
            return new ToggleResult(already, countFavorited(uid));
        }

        if (favorited) {
            int current = countFavorited(uid);
            if (!FavoriteRules.canAdd(current, already)) {
                throw new BizException(ErrorCode.FAVORITE_LIMIT,
                        "追剧已达 " + FavoriteRules.MAX_PER_USER + " 部，清理一些再加吧");
            }
        }

        LocalDateTime now = LocalDateTime.now();
        if (existing == null) {
            FavoriteEntity created = new FavoriteEntity();
            created.setUid(uid);
            created.setDramaId(dramaId);
            created.setDeleted(FavoriteRules.deletedFlag(favorited));
            created.setCreatedAt(now);
            created.setUpdatedAt(now);
            favoriteMapper.insert(created);
        } else {
            // 软删复活：同一行翻回来，created_at 保持首次收藏时间
            favoriteMapper.setDeleted(existing.getId(), FavoriteRules.deletedFlag(favorited));
        }
        return new ToggleResult(favorited, countFavorited(uid));
    }

    /** 我的追剧：只出在线剧，按收藏时间倒序 */
    public PageResult<FavoriteItemResp> list(long uid, PageParams params) {
        long total = favoriteMapper.countOnline(uid);
        if (total == 0) {
            return PageResult.empty(params.page(), params.size());
        }
        long offset = (long) (params.page() - 1) * params.size();
        List<FavoriteRow> rows = favoriteMapper.pageOnline(uid, params.size(), offset);
        if (rows.isEmpty()) {
            return PageResult.of(List.of(), total, params.page(), params.size());
        }

        List<Long> ids = rows.stream().map(FavoriteRow::getDramaId).toList();
        Map<Long, DramaEntity> dramas = dramaMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(DramaEntity::getId, Function.identity()));

        List<FavoriteItemResp> list = rows.stream()
                .map(row -> toItem(row, dramas.get(row.getDramaId())))
                .filter(java.util.Objects::nonNull)
                .toList();
        return PageResult.of(list, total, params.page(), params.size());
    }

    /** 详情页标记；未登录返回 false */
    public boolean isFavorited(Long uid, long dramaId) {
        if (uid == null) {
            return false;
        }
        FavoriteEntity existing = find(uid, dramaId);
        return existing != null && !Integer.valueOf(1).equals(existing.getDeleted());
    }

    private FavoriteEntity find(long uid, long dramaId) {
        return favoriteMapper.findAny(uid, dramaId);
    }

    /** 全局逻辑删除会自动补 deleted=0，这里不用再写 */
    private int countFavorited(long uid) {
        Long count = favoriteMapper.selectCount(new LambdaQueryWrapper<FavoriteEntity>()
                .eq(FavoriteEntity::getUid, uid));
        return count == null ? 0 : count.intValue();
    }

    private FavoriteItemResp toItem(FavoriteRow row, DramaEntity drama) {
        if (drama == null) {
            return null;
        }
        long favoritedAt = row.getFavoritedAt() == null
                ? System.currentTimeMillis()
                : row.getFavoritedAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        return new FavoriteItemResp(
                drama.getId(),
                drama.getTitle(),
                drama.getSubtitle(),
                coverUrl(drama.getCoverKey()),
                drama.getTotalEpisodes() == null ? 0 : drama.getTotalEpisodes(),
                drama.getHeat() == null ? 0L : drama.getHeat(),
                favoritedAt);
    }

    private String coverUrl(String coverKey) {
        if (coverKey == null || coverKey.isBlank()) {
            return null;
        }
        try {
            return storage.presignGet(coverKey, COVER_TTL);
        } catch (RuntimeException e) {
            log.warn("presign favorite cover failed key={}", coverKey, e);
            return null;
        }
    }
}