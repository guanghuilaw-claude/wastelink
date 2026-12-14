package com.wastelink.inspection;

public enum ReportStatus {
    PENDING("待焚烧厂确认"),
    CONFIRMED("已确认"),
    REJECTED("已驳回");

    private final String label;

    ReportStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
