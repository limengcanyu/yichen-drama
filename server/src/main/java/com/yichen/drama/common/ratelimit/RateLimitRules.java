package com.yichen.drama.common.ratelimit;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 限流的判定规则，全部是纯函数：路径怎么归一、算哪一档、key 怎么拼、窗口序号怎么算。
 * 抽出来是因为这些边界（翻页换 id 绕过、代理头伪造、窗口跨分钟）在集成测试里不好构造。
 */
public final class RateLimitRules {

    /** 三类额度。读接口频次天然高，写接口低一个量级，登录/验证码最低。 */
    public enum Bucket {
        READ, WRITE, SENSITIVE
    }

    public static final String KEY_PREFIX = "yc:v1:rate";

    private RateLimitRules() {
    }

    /** 数字段替换成 {id}：/dramas/9301 与 /dramas/9302 必须算同一个接口，否则翻页就能绕过 */
    public static String normalizePath(String path) {
        if (path == null || path.isBlank()) {
            return "/";
        }
        return path.replaceAll("/\\d+", "/{id}");
    }

    /**
     * 只把「发验证码」和「登录」算敏感档。refresh 与 logout 仍算写档——
     * refresh 每 15 分钟才一次，logout 更低频，但共享出口 IP 时挤在敏感档会误伤。
     */
    public static Bucket bucketOf(String method, String path) {
        if ("/api/v1/auth/sms-code".equals(path)
                || "/api/v1/auth/login".equals(path)
                || "/api/v1/admin/auth/login".equals(path)) {
            return Bucket.SENSITIVE;
        }
        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)
                || "OPTIONS".equalsIgnoreCase(method)) {
            return Bucket.READ;
        }
        return Bucket.WRITE;
    }

    /** 登录后按 uid 计数（共享出口 IP 的人互不误伤），匿名才退回 IP */
    public static String identity(Long uid, String clientIp) {
        if (uid != null) {
            return "uid:" + uid;
        }
        return "ip:" + (clientIp == null || clientIp.isBlank() ? "unknown" : clientIp);
    }

    public static String clientIp(HttpServletRequest request, boolean trustProxy) {
        if (trustProxy) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String first = forwarded.split(",")[0].trim();
                if (!first.isEmpty()) {
                    return first;
                }
            }
        }
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }

    /** 固定窗口序号：同一窗口内的请求共用一个计数键 */
    public static long windowIndex(long epochSeconds, int windowSeconds) {
        int window = windowSeconds <= 0 ? 60 : windowSeconds;
        return epochSeconds / window;
    }

    /** 距离下一窗口还有几秒，用于告诉用户多久后重试 */
    public static long retryAfterSeconds(long epochSeconds, int windowSeconds) {
        int window = windowSeconds <= 0 ? 60 : windowSeconds;
        long elapsed = epochSeconds % window;
        long left = window - elapsed;
        return left <= 0 ? window : left;
    }

    public static String key(String identity, String bucket, String path, long windowIndex) {
        return KEY_PREFIX + ":" + identity + ":" + bucket + ":" + normalizePath(path) + ":" + windowIndex;
    }
}