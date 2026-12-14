package com.wastelink.tenant;

/** 企业角色定位。一家企业只有一个。 */
public enum TenantType {
    SUPPLIER("供应端"),
    SERVICE_PROVIDER("供应链服务企业"),
    INCINERATOR("垃圾焚烧厂");

    private final String label;

    TenantType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
