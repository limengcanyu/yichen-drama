package com.yichen.drama.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yichen.drama.admin.config.AdminProperties;
import com.yichen.drama.admin.domain.AdminLoginRules;
import com.yichen.drama.admin.domain.AdminRole;
import com.yichen.drama.admin.domain.PasswordHasher;
import com.yichen.drama.admin.entity.AdminUserEntity;
import com.yichen.drama.admin.mapper.AdminUserMapper;
import com.yichen.drama.auth.domain.JwtProvider;
import com.yichen.drama.common.auth.AdminContext;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.time.ZoneId;

/** 后台登录、身份校验与首个超管引导。 */
@Service
public class AdminAuthService {

    private static final Logger log = LoggerFactory.getLogger(AdminAuthService.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    /** 账号不存在时也跑一次哈希校验，避免用响应时间试探账号是否存在 */
    private static final String DUMMY_HASH = PasswordHasher.hash("dummy-password-for-timing");

    private final AdminUserMapper adminUserMapper;
    private final JwtProvider jwtProvider;
    private final AdminProperties props;
    private final AdminLoginThrottle throttle;

    public AdminAuthService(AdminUserMapper adminUserMapper, JwtProvider jwtProvider,
                            AdminProperties props, AdminLoginThrottle throttle) {
        this.adminUserMapper = adminUserMapper;
        this.jwtProvider = jwtProvider;
        this.props = props;
        this.throttle = throttle;
    }

    /** role 是枚举名，capabilities 是它的能力位清单（同一个映射表，登录与 /me 共用）。 */
    public record LoginResult(String token, long expiresAt, String displayName, String role,
                              List<String> capabilities) {
    }

    public LoginResult login(String username, String password) {
        // 锁定期内密码正确也不放行：先判锁，再查库
        throttle.requireNotLocked(username);
        AdminUserEntity admin = adminUserMapper.selectOne(new LambdaQueryWrapper<AdminUserEntity>()
                .eq(AdminUserEntity::getUsername, username));
        if (admin == null) {
            PasswordHasher.verify(password, DUMMY_HASH);
            if (throttle.onFailure(username)) {
                throw new BizException(ErrorCode.ADMIN_LOGIN_LOCKED,
                        "登录失败次数过多，" + AdminLoginRules.lockHint(props.getLoginLock()));
            }
            throw new BizException(ErrorCode.ADMIN_LOGIN_FAILED);
        }
        if (!PasswordHasher.verify(password, admin.getPasswordHash())) {
            if (throttle.onFailure(username)) {
                throw new BizException(ErrorCode.ADMIN_LOGIN_LOCKED,
                        "登录失败次数过多，" + AdminLoginRules.lockHint(props.getLoginLock()));
            }
            throw new BizException(ErrorCode.ADMIN_LOGIN_FAILED);
        }
        if (admin.getStatus() == null || admin.getStatus() != 1) {
            // 密码已对，只是账号被停用：不计数，否则「停用后被锁」看起来像被攻击
            throw new BizException(ErrorCode.ACCOUNT_BANNED);
        }
        throttle.clear(admin.getUsername());
        admin.setLastLoginAt(LocalDateTime.now(ZONE));
        adminUserMapper.updateById(admin);

        String role = AdminRole.of(admin.getRole()).name();
        JwtProvider.IssuedToken issued = jwtProvider.issueAdmin(admin.getId(),
                admin.getDisplayName().isBlank() ? admin.getUsername() : admin.getDisplayName(),
                role, props.getTokenTtl().toSeconds());
        return new LoginResult(issued.value(), issued.expiresAt().toEpochMilli(), admin.getDisplayName(), role,
                capabilityCodes(AdminRole.of(role)));
    }

    /** 每次后台请求回查：账号还在、没停用，角色以库为准。 */
    public AdminContext.Principal requireActive(AdminContext.Principal token) {
        if (token == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        AdminUserEntity admin = adminUserMapper.selectById(token.id());
        if (admin == null) {
            // 令牌指向的账号已被删除：这是「会话失效」而不是「权限不足」。
            // 返回 403 会让前端只弹一句"没有后台访问权限"并停在原页面，用户无路可走。
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (admin.getStatus() == null || admin.getStatus() != 1) {
            throw new BizException(ErrorCode.ACCOUNT_BANNED);
        }
        return new AdminContext.Principal(admin.getId(), admin.getUsername(), admin.getDisplayName(),
                AdminRole.of(admin.getRole()));
    }

    /** 能力位清单，按枚举声明顺序输出，方便前端与测试稳定比对。 */
    public static List<String> capabilityCodes(AdminRole role) {
        return role.capabilities().stream().map(Enum::name).toList();
    }

    public AdminUserEntity findById(long id) {
        return adminUserMapper.selectById(id);
    }

    /**
     * 启动引导：表里没有账号且配置了密码时建超管。
     * 不覆盖已有账号，避免每次启动都重置密码。
     */
    public void bootstrap() {
        Long count = adminUserMapper.selectCount(new LambdaQueryWrapper<>());
        if (count != null && count > 0) {
            return;
        }
        String password = props.getBootstrapPassword();
        if (password == null || password.isBlank()) {
            log.warn("admin_user 为空且未配置 YC_ADMIN_PASSWORD，后台无法登录");
            return;
        }
        AdminUserEntity admin = new AdminUserEntity();
        admin.setUsername(props.getBootstrapUsername());
        admin.setPasswordHash(PasswordHasher.hash(password));
        admin.setDisplayName(props.getBootstrapDisplayName());
        admin.setRole(AdminRole.SUPER_ADMIN.name());
        admin.setStatus(1);
        adminUserMapper.insert(admin);
        log.info("已创建首个后台超管 username={}，请尽快修改密码", admin.getUsername());
    }
}