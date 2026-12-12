package com.yichen.drama.admin;

import com.yichen.drama.admin.domain.AdminRole;
import com.yichen.drama.admin.mapper.AdminUserMapper;
import com.yichen.drama.admin.service.AdminAuthService;
import com.yichen.drama.admin.service.AdminLoginThrottle;
import com.yichen.drama.auth.domain.JwtProvider;
import com.yichen.drama.common.auth.AdminContext;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 后台令牌回查：账号被删与令牌失效必须是同一类结果。
 * <p>
 * 之前账号被删除时返回 403「没有后台访问权限」，前端只会弹一句话停在原页面，
 * 用户既进不去也退不出来；应该按会话失效（401）处理，让前端清令牌回登录页。
 */
class AdminAuthServiceTest {

    private final AdminUserMapper mapper = mock(AdminUserMapper.class);
    private final AdminAuthService service = new AdminAuthService(
            mapper, mock(JwtProvider.class), mock(com.yichen.drama.admin.config.AdminProperties.class),
            mock(AdminLoginThrottle.class));

    @Test
    @DisplayName("令牌指向的账号已删除：返回未登录（401），不是权限不足（403）")
    void deletedAccountIsUnauthorized() {
        when(mapper.selectById(anyLong())).thenReturn(null);
        AdminContext.Principal principal = new AdminContext.Principal(1L, "gone", "已删除", AdminRole.SUPER_ADMIN);

        assertThatThrownBy(() -> service.requireActive(principal))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).errorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
    }

    @Test
    @DisplayName("没有令牌上下文：返回未登录")
    void missingPrincipalIsUnauthorized() {
        assertThatThrownBy(() -> service.requireActive(null))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).errorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
    }
}