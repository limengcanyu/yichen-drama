package com.yichen.drama.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * 接口文档（OpenAPI）元信息。
 *
 * <p>只在 local profile 生效，和 application-local.yml 里的 springdoc 开关配套：
 * 生产 profile 下 springdoc 整体关闭，这个 Bean 也不会被加载，不存在“文档页忘了关”的风险。
 */
@Configuration
@Profile("local")
public class OpenApiConfig {

    private static final String BEARER = "bearerAuth";

    /** 跟 /api/v1/system/info 同源（Maven 滤过 pom 的版本），文档里的版本号不再手写。 */
    private final String version;

    public OpenApiConfig(@Value("${yichen.drama.version}") String version) {
        this.version = version;
    }

    @Bean
    public OpenAPI yichenDramaOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("易宸短剧 API")
                        .version(version)
                        .description("""
                                竖屏短剧应用的后端接口。

                                观众端接口以 `/api/v1/content`、`/api/v1/play`、`/api/v1/wallet` 为主；
                                运营后台接口统一在 `/api/v1/admin` 下，用后台登录拿到的 token（独立于观众端）。

                                统一响应体：`{ "code": 0, "message": "ok", "data": ..., "traceId": "..." }`，
                                业务失败时 `code` 为非 0（见 docs/05-接口规范.md 的错误码表）。""")
                        .license(new License().name("MIT").url("https://github.com/limengcanyu/yichen-drama/blob/main/LICENSE"))
                        .contact(new Contact().name("yichen-drama").url("https://github.com/limengcanyu/yichen-drama")))
                .components(new Components().addSecuritySchemes(BEARER,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("观众端与后台各有一套 token，互不通用")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }
}