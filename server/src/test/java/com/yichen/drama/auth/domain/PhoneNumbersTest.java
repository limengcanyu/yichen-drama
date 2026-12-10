package com.yichen.drama.auth.domain;

import com.yichen.drama.common.error.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PhoneNumbersTest {

    @ParameterizedTest
    @ValueSource(strings = {"13800001111", "19912345678", "17012345678"})
    @DisplayName("合法大陆手机号原样返回")
    void acceptValid(String phone) {
        assertThat(PhoneNumbers.require(phone)).isEqualTo(phone);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "1380000111", "138000011112", "12800001111", "abcdefghijk", "+8613800001111"})
    @DisplayName("长度、段号、非数字一律拒绝")
    void rejectInvalid(String phone) {
        assertThatThrownBy(() -> PhoneNumbers.require(phone)).isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("脱敏与默认昵称")
    void maskAndNickname() {
        assertThat(PhoneNumbers.mask("13800001111")).isEqualTo("138****1111");
        assertThat(PhoneNumbers.defaultNickname("13800001111")).isEqualTo("用户1111");
    }
}
