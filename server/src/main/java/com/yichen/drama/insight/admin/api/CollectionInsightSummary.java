package com.yichen.drama.insight.admin.api;

/**
 * 专题效果的四个环节。
 *
 * shows / views / clicks 是次数（含匿名），*Users 是去重人数（只算登录用户，uid > 0），
 * 与 P10-02 漏斗同一套口径。三个 rate 的分母依次是上一环节的人数，0 除返回 0。
 *
 * playUsers 是「点过本题成员剧、也看过成员剧」的人数（交集），不是这些剧区间的全部播放人数——
 * 后者会把从首页、剧场进来的观众算进来，让专题看着像立了功。
 */
public record CollectionInsightSummary(
        long shows,
        long views,
        long clicks,
        long showUsers,
        long viewUsers,
        long clickUsers,
        long playUsers,
        double showToView,
        double viewToClick,
        double clickToPlay) {
}
