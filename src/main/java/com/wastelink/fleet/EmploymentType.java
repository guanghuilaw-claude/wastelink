package com.wastelink.fleet;

/** 司机与企业的关系。 */
public enum EmploymentType {
    EMPLOYED("雇佣"),
    AFFILIATED("挂靠");

    private final String label;

    EmploymentType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
