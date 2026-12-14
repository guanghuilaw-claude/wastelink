package com.wastelink.pricing;

import java.math.BigDecimal;

/** 单张地磅单的计价结果。 */
public record Quote(Result result, String tierLabel, BigDecimal basePrice, BigDecimal deductionRate,
                    BigDecimal unitPrice, BigDecimal amount, String note) {
    public enum Result {
        /** 已计价 */
        PRICED,
        /** 拒收，金额为 0 */
        REJECTED,
        /** 落在“双方议定”档且合同未填单价，需人工议价 */
        NEGOTIATION
    }
}
