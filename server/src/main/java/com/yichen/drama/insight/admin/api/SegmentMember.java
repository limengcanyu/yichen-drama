package com.yichen.drama.insight.admin.api;

import java.time.LocalDateTime;

/**
 * 分群名单里的一个人（P12-02）。
 *
 * <p>手机号只给脱敏值；完整号走单独接口，且在服务端校验超管并写审计。
 * 窗口口径下 {@code window*} 只算窗口内，{@code total*} 始终是全站累计；
 * 累计口径下两组字段相等。
 */
public record SegmentMember(
        long uid,
        String nickname,
        String phoneMasked,
        int status,
        LocalDateTime registeredAt,
        long windowCents,
        long totalCents,
        long windowUnlocks,
        long totalUnlocks,
        LocalDateTime lastPlayAt) {
}