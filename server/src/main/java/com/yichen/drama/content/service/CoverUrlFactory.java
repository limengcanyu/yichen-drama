package com.yichen.drama.content.service;

import com.yichen.drama.infra.storage.ObjectStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 封面签名地址的唯一出口。签名失败不该让整页 500，所以降级成 null，前端走兜底图。
 * 早期页面（ContentQueryService / AdminContentService）里各有一份私有实现，P15 起新代码统一走这里。
 */
@Component
public class CoverUrlFactory {

    private static final Logger log = LoggerFactory.getLogger(CoverUrlFactory.class);

    /**
     * 封面签名有效期。后台是常开页面、H5 列表也有内存缓存，15 分钟的签名活不过一次演示，
     * 图片会静默变成破图；封面是公开缩略图，放长到 12 小时没有泄露面，也省掉反复签名的开销。
     * 各页统一引用本常量，别再各写一份。
     */
    public static final Duration COVER_TTL = Duration.ofHours(12);

    private final ObjectStorage storage;

    public CoverUrlFactory(ObjectStorage storage) {
        this.storage = storage;
    }

    public String of(String coverKey) {
        if (coverKey == null || coverKey.isBlank()) {
            return null;
        }
        try {
            return storage.presignGet(coverKey, COVER_TTL);
        } catch (RuntimeException e) {
            log.warn("presign cover failed key={}", coverKey, e);
            return null;
        }
    }
}