package com.wastelink.contract;

public enum ContractStatus {
    DRAFT("草稿"),
    PENDING_CONFIRM("待对方确认"),
    ACTIVE("生效"),
    TERMINATED("已终止");

    private final String label;

    ContractStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean editable() {
        return this == DRAFT || this == PENDING_CONFIRM;
    }
}
