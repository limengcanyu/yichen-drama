package com.yichen.drama.user.favorite.domain;

/**
 * 追剧收藏的纯规则：上限判定与状态翻转。
 * 放成纯函数是为了单测能直接覆盖边界，不用起 Spring。
 */
public final class FavoriteRules {

    /** 单用户追剧上限，与 docs/06「收藏上限 500 部」一致 */
    public static final int MAX_PER_USER = 500;

    private FavoriteRules() {
    }

    /**
     * 是否还能再加一部。
     * 已经在追的剧（含取消后又加回来）不占新额度，所以只有「当前未追」时才检查上限。
     *
     * @param currentCount 当前收藏中的部数（deleted=0）
     * @param alreadyFavorited 这部剧本轮之前是否已在追
     */
    public static boolean canAdd(int currentCount, boolean alreadyFavorited) {
        if (alreadyFavorited) {
            return true;
        }
        return currentCount < MAX_PER_USER;
    }

    /** 软删标记翻转：返回该行应写入的 deleted 值 */
    public static int deletedFlag(boolean favorited) {
        return favorited ? 0 : 1;
    }
}
