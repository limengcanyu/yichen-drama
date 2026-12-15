package com.yichen.drama.admin.domain;

import java.util.EnumSet;
import java.util.Set;

/** 后台角色。字符串进库，只增不改。 */
public enum AdminRole {

    SUPER_ADMIN("超管"),
    OPERATOR("运营");

    private final String label;

    AdminRole(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /**
     * 角色到能力位的唯一映射。前端不复制这张表：登录与 /me 都把结果下发。
     *
     * <p>运营能写内容但不能删（删了不可恢复，连带文件与用户进度）、不能管账号、
     * 不能看操作日志、不能跑分区 DDL。
     */
    public Set<AdminCapability> capabilities() {
        if (this == SUPER_ADMIN) {
            return EnumSet.allOf(AdminCapability.class);
        }
        return EnumSet.of(AdminCapability.CONTENT_WRITE, AdminCapability.COLLECTION_WRITE);
    }

    public boolean has(AdminCapability capability) {
        return capabilities().contains(capability);
    }

    public static AdminRole of(String value) {
        for (AdminRole role : values()) {
            if (role.name().equals(value)) {
                return role;
            }
        }
        return OPERATOR;
    }
}
