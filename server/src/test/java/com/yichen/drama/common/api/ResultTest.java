package com.yichen.drama.common.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ResultTest {

    @Test
    @DisplayName("成功响应：code 为 0，data 原样透出")
    void ok_shouldCarryDataAndZeroCode() {
        Result<String> result = Result.ok("hello");

        assertThat(result.code()).isZero();
        assertThat(result.message()).isEqualTo("ok");
        assertThat(result.data()).isEqualTo("hello");
    }

    @Test
    @DisplayName("失败响应：data 为 null，不泄露内部信息")
    void fail_shouldNotCarryData() {
        Result<Void> result = Result.fail(40001, "金币不足");

        assertThat(result.code()).isEqualTo(40001);
        assertThat(result.message()).isEqualTo("金币不足");
        assertThat(result.data()).isNull();
    }
}