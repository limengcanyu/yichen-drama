package com.yichen.drama.insight.admin.api;

/**
 * 专题里某一部剧的表现。
 *
 * playedUsers 是「点过这部剧、也在区间内看过这部剧」的人数，clickToPlay = playedUsers / clickUsers。
 * 刻意不出「这部剧区间内的全部播放人数」：那里面绝大多数是从别的入口进来的，
 * 摆在专题页上会被读成「专题带来的播放」。
 */
public record CollectionMemberInsight(
        long dramaId,
        String title,
        long clicks,
        long clickUsers,
        long playedUsers,
        double clickToPlay) {
}
