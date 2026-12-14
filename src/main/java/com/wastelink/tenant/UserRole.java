package com.wastelink.tenant;

/** 账号角色。 */
public enum UserRole {
    PLATFORM_ADMIN("平台管理员"),
    OWNER("负责人"),
    SUPERVISOR("主管"),
    OPERATOR("操作员");

    private final String label;

    UserRole(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean isEnterpriseRole() {
        return this != PLATFORM_ADMIN;
    }
}
