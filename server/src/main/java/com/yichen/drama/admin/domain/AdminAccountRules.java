package com.yichen.drama.admin.domain;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;

import java.util.regex.Pattern;

/**
 * 后台账号的入参与越权规则。抽成纯函数，方便单测，也保证 service 与测试用同一套口径。
 * 只做「能不能」，不碰数据库；「最后一个超管」这类需要查库的判断在 service 里。
 */
public final class AdminAccountRules {

    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_]{4,32}$");
    private static final Pattern HAS_LETTER = Pattern.compile("[A-Za-z]");
    private static final Pattern HAS_DIGIT = Pattern.compile("\\d");

    public static final int PASSWORD_MIN = 8;
    public static final int PASSWORD_MAX = 64;

    private AdminAccountRules() {
    }

    /** 用户名 4–32 位字母/数字/下划线；不合法按参数错误处理。 */
    public static void requireValidUsername(String username) {
        if (username == null || !USERNAME.matcher(username).matches()) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
    }

    /** 密码 8–64 位，字母与数字都要有；弱密码单独给 61005，前端能直接提示。 */
    public static void requireStrongPassword(String password) {
        if (password == null || password.length() < PASSWORD_MIN || password.length() > PASSWORD_MAX
                || !HAS_LETTER.matcher(password).find() || !HAS_DIGIT.matcher(password).find()) {
            throw new BizException(ErrorCode.ADMIN_PASSWORD_WEAK);
        }
    }

    public static void requireRole(String role) {
        if (role == null || (!AdminRole.SUPER_ADMIN.name().equals(role) && !AdminRole.OPERATOR.name().equals(role))) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
    }

    public static void requireStatus(int status) {
        if (status != 1 && status != 2) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
    }

    /** 停用或降级自己一律拒绝，避免超管把自己锁在门外。 */
    public static void forbidSelf(long actorId, long targetId, String action) {
        if (actorId == targetId) {
            throw new BizException(ErrorCode.ADMIN_MODIFY_SELF);
        }
    }

    /**
     * 目标当前是启用中的超管，且全站只剩这一个时，不允许停用或降级。
     * @param targetIsActiveSuper 目标是否「status=1 且 role=SUPER_ADMIN」
     * @param activeSuperCount    库里启用中的超管总数
     */
    public static void forbidLastSuper(boolean targetIsActiveSuper, long activeSuperCount) {
        if (targetIsActiveSuper && activeSuperCount <= 1) {
            throw new BizException(ErrorCode.ADMIN_LAST_SUPER);
        }
    }

    public static boolean isActiveSuper(String role, Integer status) {
        return status != null && status == 1 && AdminRole.SUPER_ADMIN.name().equals(role);
    }

    public static String displayNameOr(String displayName, String username) {
        return displayName == null || displayName.isBlank() ? username : displayName.trim();
    }
}