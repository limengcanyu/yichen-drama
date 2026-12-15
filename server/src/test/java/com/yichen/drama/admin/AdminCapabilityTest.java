package com.yichen.drama.admin;

import com.yichen.drama.admin.domain.AdminCapability;
import com.yichen.drama.admin.domain.AdminRole;
import com.yichen.drama.admin.service.AdminAuthService;
import com.yichen.drama.common.auth.AdminContext;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** P18-01 能力位：角色映射与守卫，不碰库。 */
@DisplayName("P18-01 后台能力位")
class AdminCapabilityTest {

    @AfterEach
    void clear() {
        AdminContext.clear();
    }

    private static void asRole(AdminRole role) {
        AdminContext.set(new AdminContext.Principal(1L, "tester", "测试", role));
    }

    @Test
    @DisplayName("超管七个能力位全有")
    void superAdminHasAll() {
        assertThat(AdminRole.SUPER_ADMIN.capabilities())
                .containsExactlyInAnyOrder(AdminCapability.values());
        assertThat(AdminRole.SUPER_ADMIN.capabilities()).hasSize(7);
    }

    @Test
    @DisplayName("运营只能写内容，删不了也管不了账号")
    void operatorIsWriteOnly() {
        Set<AdminCapability> caps = AdminRole.OPERATOR.capabilities();
        assertThat(caps).containsExactlyInAnyOrder(AdminCapability.CONTENT_WRITE, AdminCapability.COLLECTION_WRITE);
        assertThat(caps).doesNotContain(
                AdminCapability.CONTENT_DELETE,
                AdminCapability.COLLECTION_DELETE,
                AdminCapability.ACCOUNT_MANAGE,
                AdminCapability.AUDIT_VIEW,
                AdminCapability.PARTITION_MAINTAIN);
    }

    @Test
    @DisplayName("下发给前端的是枚举名，顺序稳定")
    void capabilityCodesAreStable() {
        List<String> codes = AdminAuthService.capabilityCodes(AdminRole.OPERATOR);
        assertThat(codes).containsExactly("CONTENT_WRITE", "COLLECTION_WRITE");
        assertThat(AdminAuthService.capabilityCodes(AdminRole.SUPER_ADMIN)).hasSize(7).contains("PARTITION_MAINTAIN");
    }

    @Test
    @DisplayName("守卫：没身份 401，运营越权 403，超管放行")
    void guardChecks() {
        assertThatThrownBy(() -> com.yichen.drama.admin.domain.AdminGuard.require(AdminCapability.CONTENT_DELETE))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).errorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));

        asRole(AdminRole.OPERATOR);
        assertThatCode(() -> com.yichen.drama.admin.domain.AdminGuard.require(AdminCapability.CONTENT_WRITE))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> com.yichen.drama.admin.domain.AdminGuard.require(AdminCapability.CONTENT_DELETE))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).errorCode()).isEqualTo(ErrorCode.ADMIN_FORBIDDEN));
        // 老的超管写法等价于账号管理能力
        assertThatThrownBy(com.yichen.drama.admin.domain.AdminGuard::requireSuperAdmin)
                .isInstanceOf(BizException.class);
        assertThat(com.yichen.drama.admin.domain.AdminGuard.has(AdminCapability.CONTENT_DELETE)).isFalse();

        asRole(AdminRole.SUPER_ADMIN);
        assertThatCode(() -> com.yichen.drama.admin.domain.AdminGuard.require(AdminCapability.CONTENT_DELETE))
                .doesNotThrowAnyException();
        assertThatCode(com.yichen.drama.admin.domain.AdminGuard::requireSuperAdmin).doesNotThrowAnyException();
        assertThat(com.yichen.drama.admin.domain.AdminGuard.has(AdminCapability.PARTITION_MAINTAIN)).isTrue();
    }
}