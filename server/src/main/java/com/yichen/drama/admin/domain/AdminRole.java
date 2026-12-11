package com.yichen.drama.admin.domain;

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

    public static AdminRole of(String value) {
        for (AdminRole role : values()) {
            if (role.name().equals(value)) {
                return role;
            }
        }
        return OPERATOR;
    }
}
