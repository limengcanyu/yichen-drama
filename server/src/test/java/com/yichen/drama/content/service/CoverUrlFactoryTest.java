package com.yichen.drama.content.service;

import com.yichen.drama.infra.storage.ObjectStorage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 封面地址守卫：签名有效期、失败降级、空白 key。
 *
 * 有效期这条以前踩过——各处各写 15 分钟，后台这种常开页面过一阵封面全裂，
 * 而且改一处不管用。现在只认 {@link CoverUrlFactory#COVER_TTL}，这里把它钉住。
 */
@DisplayName("封面签名地址")
class CoverUrlFactoryTest {

    private final ObjectStorage storage = mock(ObjectStorage.class);
    private final CoverUrlFactory factory = new CoverUrlFactory(storage);

    @Test
    @DisplayName("签名按天级给，不再用分钟级")
    void signsWithLongTtl() {
        when(storage.presignGet(anyString(), any())).thenReturn("https://oss/cover.jpg?sig=1");

        factory.of("drama/9304/cover/a.jpg");

        ArgumentCaptor<Duration> ttl = ArgumentCaptor.forClass(Duration.class);
        org.mockito.Mockito.verify(storage).presignGet(org.mockito.ArgumentMatchers.eq("drama/9304/cover/a.jpg"), ttl.capture());
        assertThat(ttl.getValue()).isEqualTo(CoverUrlFactory.COVER_TTL);
        assertThat(CoverUrlFactory.COVER_TTL).isGreaterThanOrEqualTo(Duration.ofHours(12));
    }

    @Test
    @DisplayName("key 为空直接返回 null，不去签名")
    void blankKeyReturnsNull() {
        assertThat(factory.of(null)).isNull();
        assertThat(factory.of("  ")).isNull();
    }

    @Test
    @DisplayName("存储挂了降级成 null，不让整页 500")
    void storageFailureDegrades() {
        when(storage.presignGet(anyString(), any())).thenThrow(new IllegalStateException("oss down"));

        assertThat(factory.of("drama/9304/cover/a.jpg")).isNull();
    }
}