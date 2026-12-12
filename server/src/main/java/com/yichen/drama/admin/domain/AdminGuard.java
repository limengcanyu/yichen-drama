package com.yichen.drama.admin.domain;

import com.yichen.drama.common.auth.AdminContext;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;

/**
 * 超管专属操作的统一校验。
 *
 * <p>之前每个 service 各写一份 {@code requireSuperAdmin}，三处重复的代价不是行数，
 * 是「新增一个超管接口时忘了写」——漏一次就是运营能改账号、能跑 DDL。
 */
public final class AdminGuard {

    private AdminGuard() {
    }

    public static void requireSuperAdmin() {
        AdminContext.Principal actor = AdminContext.require();
        if (actor.role() != AdminRole.SUPER_ADMIN) {
            throw new BizException(ErrorCode.ADMIN_FORBIDDEN);
        }
    }
}
