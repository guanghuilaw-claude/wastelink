package com.wastelink.tenant;

public enum TenantStatus {
    PENDING_REVIEW("待平台审核"),
    ACTIVE("正常"),
    REJECTED("审核未通过"),
    DISABLED("已停用");

    private final String label;

    TenantStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
