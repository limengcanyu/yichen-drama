package com.yichen.drama.content.api;

import com.yichen.drama.content.domain.DramaSort;

/**
 * 分页参数收口。越界不报错而是夹取：列表页因为一个 size=1000 挂掉毫无意义。
 */
public record PageParams(int page, int size, DramaSort sort) {

    public static final int MAX_SIZE = 50;
    public static final int DEFAULT_SIZE = 20;

    public static PageParams of(Integer page, Integer size, String sort) {
        int safePage = page == null || page < 1 ? 1 : page;
        int safeSize = size == null || size < 1 ? DEFAULT_SIZE : Math.min(size, MAX_SIZE);
        return new PageParams(safePage, safeSize, DramaSort.of(sort));
    }
}
