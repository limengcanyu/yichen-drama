package com.yichen.drama.wallet.pay;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("P19-03 渠道注册表")
class PayChannelRegistryTest {

    @Test
    @DisplayName("已开通的渠道能取到，大小写不敏感")
    void require_shouldBeCaseInsensitive() {
        PayChannelRegistry registry = new PayChannelRegistry(List.of(channel("ALIPAY", true)));
        assertThat(registry.require("alipay").code()).isEqualTo("ALIPAY");
    }

    @Test
    @DisplayName("未知渠道与未开通渠道都报 40006")
    void require_shouldRejectUnknownOrDisabled() {
        PayChannelRegistry registry = new PayChannelRegistry(List.of(channel("ALIPAY", false)));
        assertError(() -> registry.require("ALIPAY"));
        assertError(() -> registry.require("WECHAT"));
        assertError(() -> registry.require(null));
    }

    @Test
    @DisplayName("find 不判断开关：已下单渠道被关掉后，迟到的回调仍要能找到它")
    void find_shouldIgnoreEnabledFlag() {
        PayChannelRegistry registry = new PayChannelRegistry(List.of(channel("ALIPAY", false)));
        assertThat(registry.find("ALIPAY")).isNotNull();
        assertThat(registry.find("MOCK")).isNull();
    }

    private static void assertError(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).errorCode())
                .isEqualTo(ErrorCode.PAY_CHANNEL_DISABLED);
    }

    private static PayChannel channel(String code, boolean enabled) {
        PayChannel channel = mock(PayChannel.class);
        when(channel.code()).thenReturn(code);
        when(channel.enabled()).thenReturn(enabled);
        return channel;
    }
}