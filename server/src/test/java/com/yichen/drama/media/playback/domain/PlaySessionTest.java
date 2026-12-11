package com.yichen.drama.media.playback.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

/** 会话值编解码：脏值必须当「没有会话」处理，不能抛到上报链路。 */
class PlaySessionTest {

    @Test
    @DisplayName("编码后能原样解回")
    void roundTrip() {
        PlaySession session = new PlaySession(123L, 1796975000123L);
        assertThat(session.encode()).isEqualTo("123:1796975000123");
        assertThat(PlaySession.parse(session.encode())).isEqualTo(session);
    }

    @Test
    @DisplayName("startedAt 按上海时区还原")
    void startedAtUsesShanghai() {
        long millis = LocalDateTime.of(2026, 12, 11, 18, 30).atZone(ZoneId.of("Asia/Shanghai"))
                .toInstant().toEpochMilli();
        assertThat(new PlaySession(1L, millis).startedAt())
                .isEqualTo(LocalDateTime.of(2026, 12, 11, 18, 30));
    }

    @Test
    @DisplayName("空值、缺冒号、非数字都当没有会话")
    void dirtyValues() {
        assertThat(PlaySession.parse(null)).isNull();
        assertThat(PlaySession.parse("")).isNull();
        assertThat(PlaySession.parse("123")).isNull();
        assertThat(PlaySession.parse(":123")).isNull();
        assertThat(PlaySession.parse("abc:def")).isNull();
        assertThat(PlaySession.parse("123:")).isNull();
    }
}