package com.yichen.drama.media.play.api;

import java.util.List;

/**
 * 播放信息。locked 为 true 时只带价格，不带任何地址与凭证——
 * 未解锁的集不能靠前端自觉不播，服务端根本不给 token。
 * resumeAt 是续播秒数，未登录或没看过为 0，看完也归 0（从头播）。
 */
public record PlayInfoResp(
        long dramaId,
        int episodeNo,
        boolean locked,
        long coinPrice,
        String masterUrl,
        String token,
        Long expiresAt,
        List<String> profiles,
        int resumeAt) {
}
