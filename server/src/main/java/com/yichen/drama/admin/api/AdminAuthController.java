package com.yichen.drama.admin.api;

import com.yichen.drama.admin.entity.AdminUserEntity;
import com.yichen.drama.admin.service.AdminAuthService;
import com.yichen.drama.common.api.Result;
import com.yichen.drama.common.auth.AdminContext;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.ZoneId;

/** 后台登录与当前身份。除登录外，/api/v1/admin/** 都要后台令牌。 */
@RestController
@RequestMapping("/api/v1/admin/auth")
public class AdminAuthController {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final AdminAuthService adminAuthService;

    public AdminAuthController(AdminAuthService adminAuthService) {
        this.adminAuthService = adminAuthService;
    }

    @PostMapping("/login")
    public Result<AdminLoginResp> login(@Valid @RequestBody AdminLoginReq req) {
        AdminAuthService.LoginResult result = adminAuthService.login(req.username(), req.password());
        return Result.ok(new AdminLoginResp(result.token(), result.expiresAt(),
                result.displayName(), result.role(), result.capabilities()));
    }

    @GetMapping("/me")
    public Result<AdminMeResp> me() {
        AdminContext.Principal principal = AdminContext.require();
        AdminUserEntity admin = adminAuthService.findById(principal.id());
        Long lastLoginAt = admin == null || admin.getLastLoginAt() == null
                ? null
                : admin.getLastLoginAt().atZone(ZONE).toInstant().toEpochMilli();
        return Result.ok(new AdminMeResp(principal.id(), principal.username(),
                principal.displayName(), principal.role().name(),
                AdminAuthService.capabilityCodes(principal.role()), lastLoginAt));
    }
}