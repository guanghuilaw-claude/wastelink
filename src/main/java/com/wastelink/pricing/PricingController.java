package com.wastelink.pricing;

import com.wastelink.common.ApiResponse;
import com.wastelink.common.BizException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

/** 企业可查看平台默认价格，并试算。 */
@RestController
@RequestMapping("/api/pricing")
public class PricingController {
    private final PriceTemplateRepository repo;

    public PricingController(PriceTemplateRepository repo) {
        this.repo = repo;
    }

    @GetMapping("/default-template")
    @Transactional(readOnly = true)
    public ApiResponse<PricingRules> defaultTemplate() {
        return ApiResponse.ok(load().toRules());
    }

    public record TrialRequest(@NotNull @Min(0) Integer calorific,
                               @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal moisture,
                               @NotNull @DecimalMin("0") BigDecimal netWeight,
                               @Valid PricingRules rules) {
    }

    /** 试算：不传 rules 时按平台默认模板计算。 */
    @PostMapping("/trial")
    @Transactional(readOnly = true)
    public ApiResponse<Quote> trial(@Valid @RequestBody TrialRequest req) {
        PricingRules rules = req.rules() != null ? req.rules() : load().toRules();
        PricingEngine.validate(rules);
        return ApiResponse.ok(PricingEngine.quote(rules, req.calorific(), req.moisture(), req.netWeight()));
    }

    private PriceTemplate load() {
        return repo.findByDefaultTemplateTrue().orElseThrow(() -> BizException.notFound("平台默认价格模板"));
    }
}
