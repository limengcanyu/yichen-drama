package com.yichen.drama.system.api;

import com.yichen.drama.common.api.Result;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 无鉴权探活接口，只返回版本与运行环境，不暴露任何配置细节。 */
@RestController
@RequestMapping("/api/v1/system")
public class SystemController {

    private final String applicationName;
    private final String version;
    private final Environment environment;

    public SystemController(@Value("${spring.application.name}") String applicationName,
                            @Value("${yichen.drama.version}") String version,
                            Environment environment) {
        this.applicationName = applicationName;
        this.version = version;
        this.environment = environment;
    }

    @GetMapping("/info")
    public Result<SystemInfoResp> info() {
        String profile = String.join(",", environment.getActiveProfiles());
        return Result.ok(new SystemInfoResp(
                applicationName,
                version,
                profile.isBlank() ? "default" : profile,
                System.currentTimeMillis(),
                System.getProperty("java.version")
        ));
    }
}