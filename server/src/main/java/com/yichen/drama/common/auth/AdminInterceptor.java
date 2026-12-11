package com.yichen.drama.common.auth;

import com.yichen.drama.admin.service.AdminAuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 后台守卫：/api/v1/admin/** 一律要求后台身份（登录接口除外），
 * 并且每次都回查账号状态与角色——停用、改角色立即生效，不等令牌过期。
 */
@Component
public class AdminInterceptor implements HandlerInterceptor {

    private final AdminAuthService adminAuthService;

    public AdminInterceptor(AdminAuthService adminAuthService) {
        this.adminAuthService = adminAuthService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        AdminContext.Principal token = AdminContext.principal();
        AdminContext.set(adminAuthService.requireActive(token));
        return true;
    }
}