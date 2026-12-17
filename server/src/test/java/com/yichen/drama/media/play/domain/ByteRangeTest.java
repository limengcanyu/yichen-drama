package com.yichen.drama.media.play.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Range 解析的边界比主流程更容易出错：越界、开区间、后缀区间各算一遍。 */
class ByteRangeTest {

    @Test
    @DisplayName("没有 Range 头返回 null，调用方按整段处理")
    void noHeader_shouldReturnNull() {
        assertThat(ByteRange.parse(null, 1000)).isNull();
        assertThat(ByteRange.parse("  ", 1000)).isNull();
    }

    @Test
    @DisplayName("闭区间与开区间都按规范解析，长度为闭区间长度")
    void closedAndOpenRange() {
        ByteRange r = ByteRange.parse("bytes=0-1023", 4096);
        assertThat(r.start()).isZero();
        assertThat(r.end()).isEqualTo(1023);
        assertThat(r.length()).isEqualTo(1024);

        ByteRange open = ByteRange.parse("bytes=4000-", 4096);
        assertThat(open.start()).isEqualTo(4000);
        assertThat(open.end()).isEqualTo(4095);
        assertThat(open.length()).isEqualTo(96);
    }

    @Test
    @DisplayName("终点越界按对象末尾裁掉，不报错")
    void endBeyondSize_shouldClamp() {
        ByteRange r = ByteRange.parse("bytes=100-999999", 500);
        assertThat(r.end()).isEqualTo(499);
        assertThat(r.length()).isEqualTo(400);
    }

    @Test
    @DisplayName("bytes=-N 取最后 N 字节；N 大于总长时从 0 开始")
    void suffixRange() {
        assertThat(ByteRange.parse("bytes=-100", 1000)).isEqualTo(new ByteRange(900, 999));
        assertThat(ByteRange.parse("bytes=-5000", 1000)).isEqualTo(new ByteRange(0, 999));
    }

    @Test
    @DisplayName("起点越界抛 OutOfBounds，调用方回 416")
    void startBeyondSize_shouldThrowOutOfBounds() {
        assertThatThrownBy(() -> ByteRange.parse("bytes=1000-1200", 1000))
                .isInstanceOf(ByteRange.OutOfBoundsException.class);
        assertThatThrownBy(() -> ByteRange.parse("bytes=-0", 1000))
                .isInstanceOf(ByteRange.OutOfBoundsException.class);
    }

    @Test
    @DisplayName("语法不认识抛 IllegalArgumentException，调用方按无 Range 处理")
    void malformed_shouldThrowIllegalArgument() {
        assertThatThrownBy(() -> ByteRange.parse("items=0-10", 1000))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ByteRange.parse("bytes=0-10,20-30", 1000))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ByteRange.parse("bytes=abc-def", 1000))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ByteRange.parse("bytes=10-5", 1000))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
