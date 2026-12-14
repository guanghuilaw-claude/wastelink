package com.wastelink.pricing;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** 一份合同（或模板）的完整定价规则：热值档位 + 含水率规则。 */
public record PricingRule(List<PriceTier> tiers, MoistureRule moisture) {

    public PricingRule {
        tiers = List.copyOf(tiers);
        moisture = moisture == null ? MoistureRule.NONE : moisture;
    }

    /**
     * 校验规则，返回问题列表（为空表示合法）。
     * 要求：档位按热值从低到高连续排列、不重叠，覆盖全部热值（首档无下限、末档无上限）。
     */
    public List<String> validate() {
        List<String> errors = new ArrayList<>();
        if (tiers.isEmpty()) {
            errors.add("至少需要一个热值档位");
            return errors;
        }
        if (tiers.get(0).minKcal() != null) {
            errors.add("第一个档位不能设下限（需覆盖最低热值）");
        }
        if (tiers.get(tiers.size() - 1).maxKcal() != null) {
            errors.add("最后一个档位不能设上限（需覆盖最高热值）");
        }
        for (int i = 0; i < tiers.size(); i++) {
            PriceTier t = tiers.get(i);
            String name = "第 " + (i + 1) + " 档";
            if (t.type() == null) {
                errors.add(name + "缺少档位类型");
                continue;
            }
            if (t.minKcal() != null && t.maxKcal() != null && t.minKcal() >= t.maxKcal()) {
                errors.add(name + "下限必须小于上限");
            }
            if (i > 0) {
                Integer prevMax = tiers.get(i - 1).maxKcal();
                if (prevMax == null || t.minKcal() == null || !prevMax.equals(t.minKcal())) {
                    errors.add(name + "下限必须等于上一档的上限");
                }
            }
            if (t.type() == TierType.PRICED) {
                if (t.price() == null) {
                    errors.add(name + "为计价档，必须填写单价");
                } else if (t.price().signum() < 0) {
                    errors.add(name + "单价不能为负数");
                }
            } else if (t.price() != null) {
                errors.add(name + "为“" + t.type().label() + "”档，不应填写单价");
            }
        }
        MoistureRule m = moisture;
        if (m.discountRate() != null
                && (m.discountRate().signum() < 0 || m.discountRate().compareTo(BigDecimal.ONE) > 0)) {
            errors.add("含水率降价比例必须在 0 到 1 之间");
        }
        if ((m.discountThreshold() == null) != (m.discountRate() == null)) {
            errors.add("含水率降价阈值和降价比例需同时填写或同时留空");
        }
        if (m.discountThreshold() != null && m.rejectThreshold() != null
                && m.discountThreshold().compareTo(m.rejectThreshold()) > 0) {
            errors.add("含水率降价阈值不能高于拒收阈值");
        }
        return errors;
    }
}
