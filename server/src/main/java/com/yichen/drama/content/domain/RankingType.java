package com.yichen.drama.content.domain;

import java.util.Locale;

/** 榜单类型白名单。标题放在这里，前端不写中文常量。 */
public enum RankingType {

    HOT("hot", "热播榜"),
    NEW("new", "新剧榜");

    private final String key;
    private final String title;

    RankingType(String key, String title) {
        this.key = key;
        this.title = title;
    }

    public String key() {
        return key;
    }

    public String title() {
        return title;
    }

    /** 非法值回落热播榜：榜单参数写错不该让页面空着。 */
    public static RankingType of(String raw) {
        if (raw == null || raw.isBlank()) {
            return HOT;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (RankingType type : values()) {
            if (type.key.equals(normalized)) {
                return type;
            }
        }
        return HOT;
    }
}