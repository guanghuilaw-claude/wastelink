package com.wastelink.common;

/** 账号角色：企业内三级 + 平台管理员。 */
public enum UserRole {
    OWNER("负责人"),
    SUPERVISOR("主管"),
    OPERATOR("操作员"),
    PLATFORM_ADMIN("平台管理员");

    private final String label;

    UserRole(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
