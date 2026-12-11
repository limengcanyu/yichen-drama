package com.yichen.drama.insight.admin.api;

/** 区间热剧：按播放次数倒序；plays 是会话数，episodes 是用户×集去重。 */
public record TopDrama(long dramaId, String title, long plays, long finishes, long episodes,
                       long unlocks) {
}
