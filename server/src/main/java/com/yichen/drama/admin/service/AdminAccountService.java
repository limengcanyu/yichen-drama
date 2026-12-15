package com.yichen.drama.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yichen.drama.admin.api.AdminAccountResp;
import com.yichen.drama.admin.api.CreateAdminReq;
import com.yichen.drama.admin.domain.AdminAccountRules;
import com.yichen.drama.admin.domain.AdminCapability;
import com.yichen.drama.admin.domain.AdminGuard;
import com.yichen.drama.admin.domain.AdminRole;
import com.yichen.drama.admin.domain.PasswordHasher;
import com.yichen.drama.admin.entity.AdminUserEntity;
import com.yichen.drama.admin.mapper.AdminUserMapper;
import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.auth.AdminContext;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 后台账号管理，只对超管开放。
 * 越权在服务端判，不靠前端藏菜单；每个写动作都落审计。
 */
@Service
public class AdminAccountService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final String TARGET = "admin_user";

    private final AdminUserMapper adminUserMapper;
    private final AdminAuditService auditService;
    private final AdminLoginThrottle loginThrottle;

    public AdminAccountService(AdminUserMapper adminUserMapper, AdminAuditService auditService,
                               AdminLoginThrottle loginThrottle) {
        this.adminUserMapper = adminUserMapper;
        this.auditService = auditService;
        this.loginThrottle = loginThrottle;
    }

    public PageResult<AdminAccountResp> list(String keyword, String role, Integer status, int page, int size) {
        AdminGuard.require(AdminCapability.ACCOUNT_MANAGE);
        LambdaQueryWrapper<AdminUserEntity> query = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String like = keyword.trim();
            query.and(w -> w.like(AdminUserEntity::getUsername, like)
                    .or().like(AdminUserEntity::getDisplayName, like));
        }
        if (role != null && !role.isBlank()) {
            query.eq(AdminUserEntity::getRole, role.trim());
        }
        if (status != null) {
            query.eq(AdminUserEntity::getStatus, status);
        }
        query.orderByDesc(AdminUserEntity::getId);

        IPage<AdminUserEntity> result = adminUserMapper.selectPage(new Page<>(page, size), query);
        List<AdminAccountResp> rows = result.getRecords().stream().map(this::toResp).toList();
        return PageResult.of(rows, result.getTotal(), page, size);
    }

    @Transactional
    public long create(CreateAdminReq req) {
        AdminGuard.require(AdminCapability.ACCOUNT_MANAGE);
        AdminAccountRules.requireValidUsername(req.username());
        AdminAccountRules.requireStrongPassword(req.password());
        AdminAccountRules.requireRole(req.role());
        String username = req.username().trim();
        if (existsIgnoreCase(username)) {
            throw new BizException(ErrorCode.ADMIN_USERNAME_EXISTS);
        }

        AdminUserEntity admin = new AdminUserEntity();
        admin.setUsername(username);
        admin.setPasswordHash(PasswordHasher.hash(req.password()));
        admin.setDisplayName(AdminAccountRules.displayNameOr(req.displayName(), username));
        admin.setRole(req.role().trim());
        admin.setStatus(1);
        adminUserMapper.insert(admin);

        auditService.record("ADMIN_CREATE", TARGET, String.valueOf(admin.getId()),
                username + " 新建，" + AdminRole.of(admin.getRole()).label());
        return admin.getId();
    }

    @Transactional
    public void updateStatus(long id, int status) {
        AdminGuard.require(AdminCapability.ACCOUNT_MANAGE);
        AdminAccountRules.requireStatus(status);
        AdminUserEntity target = requireTarget(id);
        AdminContext.Principal actor = AdminContext.require();

        if (status == 2) {
            AdminAccountRules.forbidSelf(actor.id(), target.getId(), "停用");
            AdminAccountRules.forbidLastSuper(
                    AdminAccountRules.isActiveSuper(target.getRole(), target.getStatus()), activeSuperCount());
        }
        target.setStatus(status);
        adminUserMapper.updateById(target);
        auditService.record("ADMIN_STATUS", TARGET, String.valueOf(id),
                target.getUsername() + (status == 1 ? " 启用" : " 停用"));
    }

    @Transactional
    public void updateRole(long id, String role) {
        AdminGuard.require(AdminCapability.ACCOUNT_MANAGE);
        AdminAccountRules.requireRole(role);
        AdminUserEntity target = requireTarget(id);
        AdminContext.Principal actor = AdminContext.require();
        String newRole = role.trim();

        if (!newRole.equals(target.getRole())) {
            // 降级启用中的超管前确认还有别的超管：自己降级也走这条，避免把系统降成没有超管
            AdminAccountRules.forbidLastSuper(
                    AdminAccountRules.isActiveSuper(target.getRole(), target.getStatus()), activeSuperCount());
        }
        String oldLabel = AdminRole.of(target.getRole()).label();
        target.setRole(newRole);
        adminUserMapper.updateById(target);
        auditService.record("ADMIN_ROLE", TARGET, String.valueOf(id),
                target.getUsername() + " " + oldLabel + "→" + AdminRole.of(newRole).label());
    }

    @Transactional
    public void resetPassword(long id, String password) {
        AdminGuard.require(AdminCapability.ACCOUNT_MANAGE);
        AdminAccountRules.requireStrongPassword(password);
        AdminUserEntity target = requireTarget(id);
        target.setPasswordHash(PasswordHasher.hash(password));
        adminUserMapper.updateById(target);
        // 顺手解锁：改完密码还得等 15 分钟才能登，等于没帮上忙
        loginThrottle.clear(target.getUsername());
        // 审计只记动作，不记密码
        auditService.record("ADMIN_RESET_PASSWORD", TARGET, String.valueOf(id),
                target.getUsername() + " 重置密码");
    }

    private AdminUserEntity requireTarget(long id) {
        AdminUserEntity admin = adminUserMapper.selectById(id);
        if (admin == null) {
            throw new BizException(ErrorCode.ADMIN_NOT_FOUND);
        }
        return admin;
    }

    private boolean existsIgnoreCase(String username) {
        Long count = adminUserMapper.selectCount(new LambdaQueryWrapper<AdminUserEntity>()
                .apply("LOWER(username) = LOWER({0})", username));
        return count != null && count > 0;
    }

    private long activeSuperCount() {
        Long count = adminUserMapper.selectCount(new LambdaQueryWrapper<AdminUserEntity>()
                .eq(AdminUserEntity::getRole, AdminRole.SUPER_ADMIN.name())
                .eq(AdminUserEntity::getStatus, 1));
        return count == null ? 0 : count;
    }

    private AdminAccountResp toResp(AdminUserEntity admin) {
        return new AdminAccountResp(admin.getId(), admin.getUsername(), admin.getDisplayName(),
                AdminRole.of(admin.getRole()).name(), admin.getStatus() == null ? 2 : admin.getStatus(),
                millis(admin.getLastLoginAt()), millis(admin.getCreatedAt()));
    }

    private Long millis(LocalDateTime time) {
        return time == null ? null : time.atZone(ZONE).toInstant().toEpochMilli();
    }
}