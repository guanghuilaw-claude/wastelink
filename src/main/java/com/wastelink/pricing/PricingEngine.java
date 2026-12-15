package com.wastelink.pricing;

import com.wastelink.common.BizException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 计价引擎（需求文档 v2.0 第 6 节）。无状态纯函数，便于单测。
 * <ul>
 *   <li>结算重量取地磅单净重，热值、含水率取第三方检测报告。</li>
 *   <li>按低位热值落档，左闭右开，分界值归高一档。</li>
 *   <li>含水率 &gt; 拒收线：拒收；含水率 &gt; 降价线：单价按比例下调。</li>
 *   <li>单价、金额保留 2 位小数，四舍五入。</li>
 * </ul>
 */
public final class PricingEngine {
    private PricingEngine() {
    }

    public static Quote quote(PricingRules rules, int calorific, BigDecimal moisture, BigDecimal netWeight) {
        PriceTier tier = rules.tiers().stream().filter(t -> t.contains(calorific)).findFirst()
                .orElseThrow(() -> BizException.badRequest("热值 " + calorific + " 大卡未落在任何价格档位"));
        String label = tier.label();

        if (moisture.compareTo(rules.moistureRejectThreshold()) > 0) {
            return rejected(label, "含水率 " + moisture.stripTrailingZeros().toPlainString() + "% 超过 "
                    + rules.moistureRejectThreshold().stripTrailingZeros().toPlainString() + "%，拒收");
        }
        if (tier.rejected()) {
            return rejected(label, "热值 " + calorific + " 大卡落在拒收档（" + label + "）");
        }

        BigDecimal rate = moisture.compareTo(rules.moistureThreshold()) > 0
                ? rules.moistureDeductionRate() : BigDecimal.ZERO;
        String moistureNote = rate.signum() > 0
                ? "含水率超过 " + rules.moistureThreshold().stripTrailingZeros().toPlainString() + "%，降价 "
                + rate.movePointRight(2).stripTrailingZeros().toPlainString() + "%" : null;

        if (tier.unitPrice() == null) {
            return new Quote(Quote.Result.NEGOTIATION, label, null, rate, null, BigDecimal.ZERO.setScale(2),
                    join("该档位为双方议定价，需填写单价", moistureNote));
        }
        BigDecimal unit = tier.unitPrice().multiply(BigDecimal.ONE.subtract(rate)).setScale(2, RoundingMode.HALF_UP);
        BigDecimal amount = unit.multiply(netWeight).setScale(2, RoundingMode.HALF_UP);
        return new Quote(Quote.Result.PRICED, label, tier.unitPrice(), rate, unit, amount, moistureNote);
    }

    /** 未抽检车次的档位标签 */
    public static final String UNSAMPLED = "未抽检";
    /** 人工定价后的备注 */
    public static final String NOTE_NEGOTIATED = "议定价";
    public static final String NOTE_UNSAMPLED_MANUAL = "未抽检，人工定价";
    /** 未抽检按合格单价计价的备注 */
    public static final String NOTE_UNSAMPLED = "未抽检，视为合格，按合格单价计价";
    /** 改动了按规则算出的单价（须写原因，原因记在结算单操作记录里） */
    public static final String NOTE_OVERRIDDEN = "人工改价";

    /**
     * 未抽检车次（需求 6.5）：未抽检即视为合格，不拒收、不扣含水率，按合同的合格单价计价。
     * 合格单价是合同必填项；只有早先签的合同可能为空，这类车次待人工定价。
     */
    public static Quote quoteUnsampled(BigDecimal qualifiedPrice, BigDecimal netWeight) {
        if (qualifiedPrice == null) {
            return new Quote(Quote.Result.NEGOTIATION, UNSAMPLED, null, BigDecimal.ZERO, null,
                    BigDecimal.ZERO.setScale(2), "未抽检，视为合格；合同未填合格单价，需人工定价");
        }
        BigDecimal unit = qualifiedPrice.setScale(2, RoundingMode.HALF_UP);
        return new Quote(Quote.Result.PRICED, UNSAMPLED, unit, BigDecimal.ZERO, unit,
                unit.multiply(netWeight).setScale(2, RoundingMode.HALF_UP), NOTE_UNSAMPLED);
    }

    /** 用人工议定的基准单价重新计价（仍按含水率规则扣减；未抽检车次不扣）。 */
    public static Quote quoteNegotiated(Quote q, BigDecimal negotiatedBasePrice, BigDecimal netWeight) {
        BigDecimal rate = q.deductionRate() == null ? BigDecimal.ZERO : q.deductionRate();
        BigDecimal unit = negotiatedBasePrice.multiply(BigDecimal.ONE.subtract(rate))
                .setScale(2, RoundingMode.HALF_UP);
        return new Quote(Quote.Result.PRICED, q.tierLabel(), negotiatedBasePrice, rate, unit,
                unit.multiply(netWeight).setScale(2, RoundingMode.HALF_UP),
                UNSAMPLED.equals(q.tierLabel()) ? NOTE_UNSAMPLED_MANUAL : NOTE_NEGOTIATED);
    }

    /** 该计价结果是否来自人工定价（可再次修改） */
    public static boolean isManual(Quote q) {
        return q.result() == Quote.Result.PRICED
                && (NOTE_NEGOTIATED.equals(q.note()) || NOTE_UNSAMPLED_MANUAL.equals(q.note())
                || NOTE_OVERRIDDEN.equals(q.note()));
    }

    /**
     * 校验并排序档位：从 0 开始、首尾相接、不重叠，最后一档无上限。
     */
    public static List<PriceTier> normalize(List<PriceTier> tiers) {
        if (tiers == null || tiers.isEmpty()) {
            throw BizException.badRequest("至少需要一个热值档位");
        }
        List<PriceTier> sorted = new ArrayList<>(tiers);
        sorted.sort(Comparator.comparing(PriceTier::minCalorific));
        int expectedMin = 0;
        for (int i = 0; i < sorted.size(); i++) {
            PriceTier t = sorted.get(i);
            boolean last = i == sorted.size() - 1;
            if (t.minCalorific() != expectedMin) {
                throw BizException.badRequest(expectedMin == 0
                        ? "第一个档位应从 0 大卡开始"
                        : "档位不连续：" + expectedMin + " 大卡处有缺口或重叠");
            }
            if (last && t.maxCalorific() != null) {
                throw BizException.badRequest("最后一个档位应不设上限");
            }
            if (!last && (t.maxCalorific() == null || t.maxCalorific() <= t.minCalorific())) {
                throw BizException.badRequest("档位 " + t.minCalorific() + " 起的上限必须大于下限");
            }
            if (t.rejected() && t.unitPrice() != null) {
                throw BizException.badRequest("拒收档位不能填写单价");
            }
            if (t.unitPrice() != null && t.unitPrice().signum() < 0) {
                throw BizException.badRequest("单价不能为负数");
            }
            expectedMin = last ? expectedMin : t.maxCalorific();
        }
        return sorted;
    }

    public static void validate(PricingRules rules) {
        normalize(rules.tiers());
        if (rules.moistureRejectThreshold().compareTo(rules.moistureThreshold()) < 0) {
            throw BizException.badRequest("含水率拒收线不能低于降价线");
        }
    }

    private static Quote rejected(String label, String note) {
        return new Quote(Quote.Result.REJECTED, label, null, BigDecimal.ZERO, null, BigDecimal.ZERO.setScale(2), note);
    }

    private static String join(String a, String b) {
        return b == null ? a : a + "；" + b;
    }
}
