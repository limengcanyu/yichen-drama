package com.yichen.drama.media.playback.api;

/** 服务端实际落库的值，前端据此纠正本地进度（上报更小值会被拒绝前进）。 */
public record ProgressResp(int positionSec, boolean finished) {
}
