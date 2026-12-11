package com.yichen.drama.admin;

import com.yichen.drama.admin.domain.PasswordHasher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("P5-01 后台密码哈希")
class PasswordHasherTest {

    @Test
    @DisplayName("同一密码两次哈希不同（盐随机），但都能校验通过")
    void saltedAndVerifiable() {
        String a = PasswordHasher.hash("yc-admin-2026");
        String b = PasswordHasher.hash("yc-admin-2026");

        assertThat(a).isNotEqualTo(b).startsWith("pbkdf2$120000$");
        assertThat(PasswordHasher.verify("yc-admin-2026", a)).isTrue();
        assertThat(PasswordHasher.verify("yc-admin-2026", b)).isTrue();
    }

    @Test
    @DisplayName("密码错、格式不合法一律 false，不抛异常")
    void rejectsWrongOrMalformed() {
        String stored = PasswordHasher.hash("right-password");

        assertThat(PasswordHasher.verify("wrong-password", stored)).isFalse();
        assertThat(PasswordHasher.verify("right-password", "not-a-hash")).isFalse();
        assertThat(PasswordHasher.verify("right-password", "pbkdf2$abc$xx$yy")).isFalse();
        assertThat(PasswordHasher.verify(null, stored)).isFalse();
        assertThat(PasswordHasher.verify("x", null)).isFalse();
    }

    @Test
    @DisplayName("空密码不允许哈希")
    void rejectsBlank() {
        assertThatThrownBy(() -> PasswordHasher.hash(" ")).isInstanceOf(IllegalArgumentException.class);
    }
}