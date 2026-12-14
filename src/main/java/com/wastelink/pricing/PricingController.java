package com.wastelink.pricing;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.wastelink.pricing.PricingDtos.QuoteRequest;
import com.wastelink.pricing.PricingDtos.QuoteView;
import com.wastelink.pricing.PricingDtos.TemplateView;
import com.wastelink.pricing.PricingDtos.UpdateTemplateRequest;

import jakarta.validation.Valid;

@RestController
public class PricingController {

    private final PriceTemplateService service;

    public PricingController(PriceTemplateService service) {
        this.service = service;
    }

    /** 所有登录用户可查看平台默认价格。 */
    @GetMapping("/api/price-template")
    public TemplateView defaultTemplate() {
        return service.defaultTemplate();
    }

    /** 按平台默认价格试算。 */
    @PostMapping("/api/price-template/quote")
    public QuoteView quote(@Valid @RequestBody QuoteRequest req) {
        PriceQuote q = PricingEngine.quote(service.defaultRule(), req.lhvKcal(), req.moisturePct());
        return QuoteView.of(q, req.netTon());
    }

    @PutMapping("/api/platform/price-template")
    public TemplateView updateDefault(@Valid @RequestBody UpdateTemplateRequest req) {
        return service.updateDefault(req);
    }
}
