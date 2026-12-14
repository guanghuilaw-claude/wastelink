package com.wastelink.pricing;

import java.math.BigDecimal;

/**
 * 一个热值档位，区间为 [minKcal, maxKcal)：分界值归高一档。
 * minKcal 为空表示无下限，maxKcal 为空表示无上限。
 */
public record PriceTier(Integer minKcal, Integer maxKcal, TierType type, BigDecimal price) {

    public boolean contains(int lhvKcal) {
        return (minKcal == null || lhvKcal >= minKcal) && (maxKcal == null || lhvKcal < maxKcal);
    }

    public String rangeLabel() {
        if (minKcal == null) {
            return "低于 " + maxKcal + " 大卡";
        }
        if (maxKcal == null) {
            return minKcal + " 大卡及以上";
        }
        return minKcal + "–" + maxKcal + " 大卡（不含 " + maxKcal + "）";
    }
}
