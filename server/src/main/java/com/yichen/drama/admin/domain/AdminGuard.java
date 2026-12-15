package com.yichen.drama.admin.domain;

import com.yichen.drama.common.auth.AdminContext;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;

/**
 * 后台操作的统一校验。
 *
 * <p>之前每个 service 各写一份 {@code requireSuperAdmin}，三处重复的代价不是行数，
 * 是「新增一个超管接口时忘了写」——漏一次就是运营能改账号、能跑 DDL。
 *
 * <p>现在按能力位校验（见 {@link AdminCapability}），角色到能力位的映射只在
 * {@link AdminRole#capabilities()} 里写一份，同一个清单也从登录与 /me 下发给前端。
 */
public final class AdminGuard {

    private AdminGuard() {
    }

    /** 当前身份是否具备某项能力。不抛异常，给「有就多给一块」的分支用。 */
    public static boolean has(AdminCapability capability) {
        AdminContext.Principal actor = AdminContext.principal();
        return actor != null && actor.role().has(capability);
    }

    public static void require(AdminCapability capability) {
        AdminContext.Principal actor = AdminContext.require();
        if (!actor.role().has(capability)) {
            throw new BizException(ErrorCode.ADMIN_FORBIDDEN);
        }
    }

    /** 账号管理专用的简写，等价于 {@code require(AdminCapability.ACCOUNT_MANAGE)}。 */
    public static void requireSuperAdmin() {
        require(AdminCapability.ACCOUNT_MANAGE);
    }
}