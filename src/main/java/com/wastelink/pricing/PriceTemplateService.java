package com.wastelink.pricing;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.wastelink.common.ValidationException;
import com.wastelink.pricing.PricingDtos.RuleDto;
import com.wastelink.pricing.PricingDtos.TemplateView;
import com.wastelink.pricing.PricingDtos.UpdateTemplateRequest;

@Service
public class PriceTemplateService {

    private final PriceTemplateRepository repo;

    public PriceTemplateService(PriceTemplateRepository repo) {
        this.repo = repo;
    }

    @Transactional(readOnly = true)
    public PricingRule defaultRule() {
        return loadDefault().toRule();
    }

    @Transactional(readOnly = true)
    public TemplateView defaultTemplate() {
        PriceTemplate t = loadDefault();
        return new TemplateView(t.getId(), t.getName(), RuleDto.of(t.toRule()));
    }

    @Transactional
    public TemplateView updateDefault(UpdateTemplateRequest req) {
        PricingRule rule = req.rule().toRule();
        validate(rule);
        PriceTemplate t = loadDefault();
        t.setName(req.name());
        t.applyRule(rule);
        return new TemplateView(t.getId(), t.getName(), RuleDto.of(t.toRule()));
    }

    public static void validate(PricingRule rule) {
        List<String> errors = rule.validate();
        if (!errors.isEmpty()) {
            throw new ValidationException("价格规则不合法", errors);
        }
    }

    private PriceTemplate loadDefault() {
        return repo.findByDefaultTemplateTrue()
                .orElseThrow(() -> new IllegalStateException("缺少默认价格模板，请检查数据库初始化"));
    }
}
