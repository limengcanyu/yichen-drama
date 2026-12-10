package com.yichen.drama.content.domain;

import java.util.Locale;

/** 列表排序白名单。禁止把前端传的字符串直接拼进 SQL 的 order by。 */
public enum DramaSort {

    HOT("hot"),
    NEW("new");

    private final String key;

    DramaSort(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    /** 非法值一律回落 hot，不报错：排序错了不该让整个列表挂掉。 */
    public static DramaSort of(String raw) {
        if (raw == null || raw.isBlank()) {
            return HOT;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (DramaSort sort : values()) {
            if (sort.key.equals(normalized)) {
                return sort;
            }
        }
        return HOT;
    }
}
