package com.yichen.drama.admin;

import com.yichen.drama.admin.domain.AdminAccountRules;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 后台账号规则：不碰库，只验口令、用户名与超管保护。 */
@DisplayName("P5-04 后台账号规则")
class AdminAccountRulesTest {

    private static int codeOf(Throwable e) {
        return ((BizException) e).errorCode().code();
    }

    @Test
    @DisplayName("用户名：4–32 位字母数字下划线，其余一律参数错误")
    void usernameRules() {
        assertThatCode(() -> AdminAccountRules.requireValidUsername("operator01")).doesNotThrowAnyException();
        assertThatCode(() -> AdminAccountRules.requireValidUsername("Ops_2026")).doesNotThrowAnyException();

        assertThatThrownBy(() -> AdminAccountRules.requireValidUsername("abc")).hasMessageContaining("参数");
        assertThatThrownBy(() -> AdminAccountRules.requireValidUsername("ab cd")).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> AdminAccountRules.requireValidUsername("张三abc")).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> AdminAccountRules.requireValidUsername("a".repeat(33))).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> AdminAccountRules.requireValidUsername(null)).isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("密码：8–64 位，字母与数字都要有")
    void passwordRules() {
        assertThatCode(() -> AdminAccountRules.requireStrongPassword("yc-admin-2026"))
                .doesNotThrowAnyException();
        assertThatCode(() -> AdminAccountRules.requireStrongPassword("a1234567")).doesNotThrowAnyException();

        assertThat(codeOf(catchIt("short1"))).isEqualTo(ErrorCode.ADMIN_PASSWORD_WEAK.code());
        assertThat(codeOf(catchIt("abcdefgh"))).isEqualTo(ErrorCode.ADMIN_PASSWORD_WEAK.code());
        assertThat(codeOf(catchIt("12345678"))).isEqualTo(ErrorCode.ADMIN_PASSWORD_WEAK.code());
        assertThat(codeOf(catchIt("a1".repeat(40)))).isEqualTo(ErrorCode.ADMIN_PASSWORD_WEAK.code());
    }

    private Throwable catchIt(String password) {
        try {
            AdminAccountRules.requireStrongPassword(password);
            throw new AssertionError("应当拒绝：" + password);
        } catch (BizException e) {
            return e;
        }
    }

    @Test
    @DisplayName("角色与状态只认约定值")
    void roleAndStatusRules() {
        assertThatCode(() -> AdminAccountRules.requireRole("SUPER_ADMIN")).doesNotThrowAnyException();
        assertThatCode(() -> AdminAccountRules.requireRole("OPERATOR")).doesNotThrowAnyException();
        assertThatThrownBy(() -> AdminAccountRules.requireRole("ROOT")).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> AdminAccountRules.requireRole("operator")).isInstanceOf(BizException.class);

        assertThatCode(() -> AdminAccountRules.requireStatus(1)).doesNotThrowAnyException();
        assertThatCode(() -> AdminAccountRules.requireStatus(2)).doesNotThrowAnyException();
        assertThatThrownBy(() -> AdminAccountRules.requireStatus(0)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> AdminAccountRules.requireStatus(3)).isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("不能停用自己；只剩一个启用超管时不能降级")
    void protectionRules() {
        assertThatThrownBy(() -> AdminAccountRules.forbidSelf(7, 7, "停用"))
                .isInstanceOf(BizException.class);
        assertThatCode(() -> AdminAccountRules.forbidSelf(7, 8, "停用")).doesNotThrowAnyException();

        assertThatThrownBy(() -> AdminAccountRules.forbidLastSuper(true, 1)).isInstanceOf(BizException.class);
        assertThatCode(() -> AdminAccountRules.forbidLastSuper(true, 2)).doesNotThrowAnyException();
        // 目标不是启用中的超管，随便降
        assertThatCode(() -> AdminAccountRules.forbidLastSuper(false, 1)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("启用中的超管判定只认 status=1 + SUPER_ADMIN")
    void activeSuperDetection() {
        assertThat(AdminAccountRules.isActiveSuper("SUPER_ADMIN", 1)).isTrue();
        assertThat(AdminAccountRules.isActiveSuper("SUPER_ADMIN", 2)).isFalse();
        assertThat(AdminAccountRules.isActiveSuper("OPERATOR", 1)).isFalse();
        assertThat(AdminAccountRules.isActiveSuper("SUPER_ADMIN", null)).isFalse();
    }

    @Test
    @DisplayName("显示名空则回退用户名")
    void displayNameFallback() {
        assertThat(AdminAccountRules.displayNameOr(null, "operator01")).isEqualTo("operator01");
        assertThat(AdminAccountRules.displayNameOr("  ", "operator01")).isEqualTo("operator01");
        assertThat(AdminAccountRules.displayNameOr(" 张三 ", "operator01")).isEqualTo("张三");
    }
}