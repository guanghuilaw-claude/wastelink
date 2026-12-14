package com.wastelink.pricing;

/** 热值档位类型。 */
public enum TierType {
    /** 按固定单价计价 */
    PRICED("计价"),
    /** 拒收 */
    REJECT("拒收"),
    /** 双方议定：结算时需人工填价 */
    NEGOTIATED("双方议定");

    private final String label;

    TierType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
