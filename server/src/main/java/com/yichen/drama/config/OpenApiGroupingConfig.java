package com.yichen.drama.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.tags.Tag;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把 springdoc 自动生成的控制器类名 tag（{@code admin-drama-controller} 这种）换成可读的中文分组。
 *
 * <p>为什么不在每个 Controller 上加 {@code @Tag}：71 个接口分散在 18 个控制器里，
 * 逐个加注解容易漏，也会让业务代码混进文档关注点；这里集中一张表，新增控制器时补一行即可。
 * 表里没有的 tag 原样保留，不会因为漏配而丢接口。
 */
@Configuration
@Profile("local")
public class OpenApiGroupingConfig {

    /** 展示顺序即此列表顺序：观众端在前，后台在后，系统最后。 */
    private static final Map<String, String> GROUPS = new LinkedHashMap<>();

    static {
        GROUPS.put("content-controller", "观众端 · 内容与剧集");
        GROUPS.put("play-controller", "观众端 · 播放与解锁");
        GROUPS.put("playback-controller", "观众端 · 进度与续看");
        GROUPS.put("favorite-controller", "观众端 · 追剧");
        GROUPS.put("wallet-controller", "观众端 · 钱包与充值");
        GROUPS.put("order-controller", "观众端 · 订单");
        GROUPS.put("user-controller", "观众端 · 账号与协议");
        GROUPS.put("auth-controller", "观众端 · 登录");
        GROUPS.put("event-controller", "观众端 · 埋点上报");

        GROUPS.put("admin-auth-controller", "后台 · 登录");
        GROUPS.put("admin-drama-controller", "后台 · 剧集管理");
        GROUPS.put("admin-episode-controller", "后台 · 单集管理");
        GROUPS.put("admin-insight-controller", "后台 · 数据洞察");
        GROUPS.put("reconcile-controller", "后台 · 对账");
        GROUPS.put("admin-account-controller", "后台 · 账号与角色");
        GROUPS.put("admin-audit-log-controller", "后台 · 操作日志");

        GROUPS.put("system-controller", "系统 · 基础信息");
        GROUPS.put("system-metrics-controller", "系统 · 指标");
    }

    @Bean
    public OpenApiCustomizer tagGroupingCustomizer() {
        return openApi -> {
            Map<String, Tag> present = new LinkedHashMap<>();
            for (Map.Entry<String, io.swagger.v3.oas.models.PathItem> entry : openApi.getPaths().entrySet()) {
                for (Operation op : operationsOf(entry.getValue())) {
                    List<String> raw = op.getTags();
                    if (raw == null || raw.isEmpty()) {
                        continue;
                    }
                    String readable = GROUPS.getOrDefault(raw.get(0), raw.get(0));
                    op.setTags(List.of(readable));
                    present.putIfAbsent(readable, new Tag().name(readable));
                }
            }
            // 先按表里的顺序输出已出现的分组，再补上表外（新控制器）的分组，保持 UI 稳定
            List<Tag> ordered = new ArrayList<>();
            for (String name : GROUPS.values()) {
                Tag tag = present.remove(name);
                if (tag != null) {
                    ordered.add(tag);
                }
            }
            ordered.addAll(present.values());
            openApi.setTags(ordered);
        };
    }

    private static List<Operation> operationsOf(io.swagger.v3.oas.models.PathItem item) {
        List<Operation> ops = new ArrayList<>(6);
        if (item.getGet() != null) ops.add(item.getGet());
        if (item.getPost() != null) ops.add(item.getPost());
        if (item.getPut() != null) ops.add(item.getPut());
        if (item.getDelete() != null) ops.add(item.getDelete());
        if (item.getPatch() != null) ops.add(item.getPatch());
        if (item.getHead() != null) ops.add(item.getHead());
        if (item.getOptions() != null) ops.add(item.getOptions());
        return ops;
    }
}