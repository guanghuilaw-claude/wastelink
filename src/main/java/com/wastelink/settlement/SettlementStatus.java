package com.wastelink.settlement;

public enum SettlementStatus {
    DRAFT("草稿"),
    PENDING_CONFIRM("待双方确认"),
    CONFIRMED("已确认"),
    AMENDMENT_REQUESTED("申请修改中"),
    CANCELLED("已作废");

    private final String label;

    SettlementStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
