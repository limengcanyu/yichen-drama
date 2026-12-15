package com.yichen.drama.admin.service;

import com.yichen.drama.admin.domain.AdminCapability;
import com.yichen.drama.admin.domain.AdminGuard;
import com.yichen.drama.auth.domain.PhoneNumbers;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.insight.admin.api.UserPhoneResp;
import com.yichen.drama.user.entity.AppUserEntity;
import com.yichen.drama.user.service.UserService;
import org.springframework.stereotype.Service;

/**
 * 超管查看观众完整手机号（P12-02）。列表只给脱敏号，明文必须单独走这里，
 * 每次查看落一条 {@code USER_PHONE_VIEW} 审计，detail 只记脱敏号，审计表里不出现明文。
 */
@Service
public class AdminUserPhoneService {

    public static final String ACTION = "USER_PHONE_VIEW";
    public static final String TARGET = "APP_USER";

    private final UserService userService;
    private final AdminAuditService auditService;

    public AdminUserPhoneService(UserService userService, AdminAuditService auditService) {
        this.userService = userService;
        this.auditService = auditService;
    }

    public UserPhoneResp reveal(long uid) {
        AdminGuard.require(AdminCapability.ACCOUNT_MANAGE);
        AppUserEntity user = userService.findById(uid);
        if (user == null || Integer.valueOf(1).equals(user.getDeleted())) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        String plain = userService.plainPhone(user);
        if (plain == null) {
            throw new BizException(ErrorCode.USER_PHONE_UNREADABLE);
        }
        auditService.record(ACTION, TARGET, String.valueOf(uid), PhoneNumbers.mask(plain));
        return new UserPhoneResp(uid, plain);
    }
}