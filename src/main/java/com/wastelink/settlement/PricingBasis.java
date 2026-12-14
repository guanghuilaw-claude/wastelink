package com.wastelink.settlement;

/** 结算明细的计价依据。检测为抽检，不是每张磅单都有检测报告。 */
public enum PricingBasis {
    /** 按关联的已确认检测报告（热值、含水率）计价 */
    SAMPLED("抽检"),
    /** 未抽检：按合同约定的未抽检单价，未约定则人工填价 */
    UNSAMPLED("未抽检");

    private final String label;

    PricingBasis(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
