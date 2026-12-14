package com.wastelink.pricing;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * 热值档位：[minCalorific, maxCalorific)，左闭右开，分界值归高一档。
 * maxCalorific 为空表示无上限。rejected = true 表示拒收；unitPrice 为空且未拒收表示“双方议定”。
 */
public record PriceTier(
        @NotNull @Min(0) Integer minCalorific,
        Integer maxCalorific,
        @DecimalMin("0") BigDecimal unitPrice,
        boolean rejected) {

    public boolean contains(int calorific) {
        return calorific >= minCalorific && (maxCalorific == null || calorific < maxCalorific);
    }

    public String label() {
        if (maxCalorific == null) {
            return minCalorific + " 及以上";
        }
        if (minCalorific == 0) {
            return "低于 " + maxCalorific;
        }
        return minCalorific + "-" + maxCalorific;
    }
}
