package com.yichen.drama.admin.api;

import com.yichen.drama.admin.service.AdminAccountService;
import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.api.Result;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 后台账号管理：整组接口只对超管开放，越权由 AdminAccountService 判定。 */
@RestController
@RequestMapping("/api/v1/admin/admins")
public class AdminAccountController {

    private final AdminAccountService accountService;

    public AdminAccountController(AdminAccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping
    public Result<PageResult<AdminAccountResp>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        return Result.ok(accountService.list(keyword, role, status, safePage, safeSize));
    }

    @PostMapping
    public Result<Map<String, Long>> create(@Valid @RequestBody CreateAdminReq req) {
        return Result.ok(Map.of("id", accountService.create(req)));
    }

    @PutMapping("/{id}/status")
    public Result<Void> updateStatus(@PathVariable long id, @RequestBody UpdateAdminStatusReq req) {
        accountService.updateStatus(id, req.status());
        return Result.ok();
    }

    @PutMapping("/{id}/role")
    public Result<Void> updateRole(@PathVariable long id, @Valid @RequestBody UpdateAdminRoleReq req) {
        accountService.updateRole(id, req.role());
        return Result.ok();
    }

    @PutMapping("/{id}/password")
    public Result<Void> resetPassword(@PathVariable long id, @Valid @RequestBody ResetAdminPasswordReq req) {
        accountService.resetPassword(id, req.password());
        return Result.ok();
    }
}