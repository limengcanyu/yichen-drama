package com.yichen.drama.admin;

import com.yichen.drama.admin.domain.AdminLoginRules;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("P6-03 后台登录失败锁定规则")
class AdminLoginRulesTest {

    @Test
    @DisplayName("用户名归一：去空白、转小写")
    void normalize() {
        assertThat(AdminLoginRules.normalize("  Admin ")).isEqualTo("admin");
        assertThat(AdminLoginRules.normalize("OPERATOR")).isEqualTo("operator");
        assertThat(AdminLoginRules.normalize(null)).isEmpty();
    }

    @Test
    @DisplayName("失败键与锁键用归一后的用户名，前缀符合 yc:v1 约定")
    void keys() {
        assertThat(AdminLoginRules.failKey(" Admin ")).isEqualTo("yc:v1:admin:login:fail:admin");
        assertThat(AdminLoginRules.lockKey("Admin")).isEqualTo("yc:v1:admin:login:lock:admin");
    }

    @Test
    @DisplayName("默认阈值 5 次、锁 15 分钟")
    void defaults() {
        assertThat(AdminLoginRules.DEFAULT_MAX_FAIL).isEqualTo(5);
        assertThat(AdminLoginRules.DEFAULT_LOCK).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    @DisplayName("锁定时长文案按分钟/小时/秒换算")
    void lockHint() {
        assertThat(AdminLoginRules.lockHint(Duration.ofMinutes(15))).isEqualTo("请 15 分钟后再试");
        assertThat(AdminLoginRules.lockHint(Duration.ofHours(2))).isEqualTo("请 2 小时后再试");
        assertThat(AdminLoginRules.lockHint(Duration.ofSeconds(90))).isEqualTo("请 90 秒后再试");
        assertThat(AdminLoginRules.lockHint(Duration.ZERO)).isEqualTo("请 1 秒后再试");
    }
}