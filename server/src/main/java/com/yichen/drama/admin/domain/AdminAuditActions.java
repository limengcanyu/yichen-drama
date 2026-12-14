package com.yichen.drama.admin.domain;

import java.util.Map;

/**
 * 操作日志的中文标签。
 * 历史上有两套命名风格（内容域 drama.publish / 账号域 ADMIN_CREATE），
 * 不改库里的数据，统一在这里翻译；未知动作原样返回，绝不吞。
 */
public final class AdminAuditActions {

    private static final Map<String, String> ACTIONS = Map.ofEntries(
            Map.entry("drama.create", "新建剧"),
            Map.entry("drama.update", "编辑剧"),
            Map.entry("drama.publish", "上架剧"),
            Map.entry("drama.offline", "下架剧"),
            Map.entry("drama.cover", "更换封面"),
            Map.entry("episode.create", "新建分集"),
            Map.entry("episode.update", "编辑分集"),
            Map.entry("episode.upload", "上传源片"),
            Map.entry("episode.online", "恢复分集"),
            Map.entry("episode.offline", "下架分集"),
            Map.entry("collection.create", "新建专题"),
            Map.entry("collection.update", "编辑专题"),
            Map.entry("collection.items", "调整专题成员"),
            Map.entry("collection.publish", "上架专题"),
            Map.entry("collection.offline", "下架专题"),
            Map.entry("collection.delete", "删除专题"),
            Map.entry("ADMIN_CREATE", "新建账号"),
            Map.entry("ADMIN_STATUS", "启用/停用账号"),
            Map.entry("ADMIN_ROLE", "修改角色"),
            Map.entry("ADMIN_RESET_PASSWORD", "重置密码"),
            Map.entry("USER_PHONE_VIEW", "查看用户手机号"));

    private static final Map<String, String> TARGETS = Map.of(
            "drama", "剧",
            "episode", "分集",
            "collection", "专题",
            "admin", "后台账号",
            "admin_user", "后台账号",
            "APP_USER", "观众用户");

    private AdminAuditActions() {
    }

    public static String label(String action) {
        if (action == null || action.isBlank()) {
            return "";
        }
        return ACTIONS.getOrDefault(action, action);
    }

    public static String targetLabel(String targetType) {
        if (targetType == null || targetType.isBlank()) {
            return "";
        }
        return TARGETS.getOrDefault(targetType, targetType);
    }
}