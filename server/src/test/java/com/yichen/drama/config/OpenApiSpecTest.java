package com.yichen.drama.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 校验仓库里提交的 {@code docs/openapi.json} 没被改坏。
 *
 * <p>这份文件由 {@code scripts/gen-openapi.sh} 从运行中的后端导出，是「接口全貌」在仓库里的唯一副本。
 * 它不进 Spring 上下文（不需要库、Redis、对象存储），只做静态结构校验——防止手工编辑或错误合并
 * 把一个坏文件带进 main，而 CI 却依然是绿的。
 */
class OpenApiSpecTest {

    private static JsonNode spec;
    private static JsonNode paths;

    @BeforeAll
    static void load() throws Exception {
        // 测试工作目录是 server/；也兼容从仓库根目录运行
        Path file = Path.of("..", "docs", "openapi.json");
        if (!Files.exists(file)) {
            file = Path.of("docs", "openapi.json");
        }
        assertThat(Files.exists(file))
                .as("找不到 docs/openapi.json，先跑 ./scripts/gen-openapi.sh")
                .isTrue();
        spec = new ObjectMapper().readTree(Files.readString(file));
        paths = spec.path("paths");
    }

    @Test
    @DisplayName("是 OpenAPI 3 文档，且带基本信息")
    void hasBasicInfo() {
        assertThat(spec.path("openapi").asText()).startsWith("3.");
        assertThat(spec.path("info").path("title").asText()).isEqualTo("易宸短剧 API");
        assertThat(spec.path("info").path("version").asText()).isNotBlank();
        assertThat(spec.path("info").path("description").asText()).contains("统一响应体");
    }

    @Test
    @DisplayName("接口数量与路由规模一致")
    void coversAllRoutes() {
        assertThat(paths.size()).isGreaterThanOrEqualTo(60);
        assertThat(operations()).hasSizeGreaterThanOrEqualTo(68);
    }

    @Test
    @DisplayName("核心接口都在：观众端内容/播放、后台登录/洞察、对账")
    void hasCoreEndpoints() {
        for (String required : List.of(
                "/api/v1/content/dramas",
                "/api/v1/content/dramas/{dramaId}",
                "/api/v1/play/{dramaId}/episodes/{episodeNo}",
                "/api/v1/playback/progress",
                "/api/v1/wallet/account",
                "/api/v1/orders",
                "/api/v1/auth/login",
                "/api/v1/admin/auth/login",
                "/api/v1/admin/dramas/{id}/funnel",
                "/api/v1/admin/users/segments")) {
            assertThat(paths.has(required)).as("缺接口 %s", required).isTrue();
        }
    }

    @Test
    @DisplayName("每个接口都有中文分组，且分组都在顶层 tags 里声明")
    void everyOperationTagged() {
        Set<String> declared = new HashSet<>();
        spec.path("tags").forEach(tag -> declared.add(tag.path("name").asText()));

        List<String> missing = new ArrayList<>();
        for (JsonNode op : operations()) {
            JsonNode tags = op.path("tags");
            if (tags.isEmpty()) {
                missing.add(opId(op));
                continue;
            }
            for (JsonNode tag : tags) {
                assertThat(declared).as("接口 %s 的分组未在顶层声明", opId(op)).contains(tag.asText());
            }
        }
        assertThat(missing).as("这些接口没有分组").isEmpty();
    }

    @Test
    @DisplayName("operationId 唯一，Swagger UI 的试调用不会串")
    void operationIdsAreUnique() {
        Set<String> ids = new HashSet<>();
        List<String> dup = new ArrayList<>();
        for (JsonNode op : operations()) {
            String id = op.path("operationId").asText();
            if (!id.isBlank() && !ids.add(id)) {
                dup.add(id);
            }
        }
        assertThat(dup).as("重复的 operationId").isEmpty();
    }

    @Test
    @DisplayName("带 Bearer 鉴权声明，且不收录 actuator 端点")
    void securityAndScope() {
        assertThat(spec.path("components").path("securitySchemes").has("bearerAuth")).isTrue();
        assertThat(spec.path("components").path("securitySchemes").path("bearerAuth").path("scheme")
                .asText()).isEqualTo("bearer");
        for (var it = paths.fieldNames(); it.hasNext(); ) {
            assertThat(it.next()).as("actuator 不该进接口文档").doesNotContain("/actuator");
        }
    }

    private static List<JsonNode> operations() {
        List<JsonNode> ops = new ArrayList<>();
        paths.forEach(item -> {
            for (String method : List.of("get", "post", "put", "delete", "patch")) {
                if (item.has(method)) {
                    ops.add(item.get(method));
                }
            }
        });
        return ops;
    }

    private static String opId(JsonNode op) {
        String path = op.path("summary").asText("");
        return (op.path("operationId").asText("?") + " " + path).trim();
    }
}