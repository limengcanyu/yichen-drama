package com.yichen.drama.admin.config;

import com.yichen.drama.admin.service.AdminAuthService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** 首次启动建超管；已有账号则跳过。 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private final AdminAuthService adminAuthService;

    public AdminBootstrap(AdminAuthService adminAuthService) {
        this.adminAuthService = adminAuthService;
    }

    @Override
    public void run(ApplicationArguments args) {
        adminAuthService.bootstrap();
    }
}
