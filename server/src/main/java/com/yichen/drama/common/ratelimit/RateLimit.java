package com.yichen.drama.common.ratelimit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 给单个接口单独配额度，优先于按读/写/敏感分档的默认值。
 * 例：进度上报一秒一次，用默认写档 60/分 会被误伤。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.TYPE})
public @interface RateLimit {

    /** 一个窗口内允许的次数 */
    int permits() default 60;

    /** 窗口长度（秒） */
    int windowSeconds() default 60;

    /** 桶名，进 Redis key，便于排查是谁被打满 */
    String name() default "";
}