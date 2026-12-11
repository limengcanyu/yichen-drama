package com.yichen.drama.insight.admin.api;

/** 区间热剧：按播放集数倒序。 */
public record TopDrama(long dramaId, String title, long plays, long finishes, long unlocks) {
}
